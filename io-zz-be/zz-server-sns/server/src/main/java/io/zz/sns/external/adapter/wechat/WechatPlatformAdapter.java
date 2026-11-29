package io.zz.sns.external.adapter.wechat;

import com.google.common.collect.Lists;
import io.zz.sns.external.adapter.PlatformAdapter;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.Message;
import io.zz.sns.external.service.AccountTokenService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 微信平台适配器：公众号 / 服务号共用。
 * <p>
 * token：GET /cgi-bin/token，缓存到 sns_external_account_token（提前 5 分钟过期）；
 * 粉丝：GET /cgi-bin/user/get 拉 openid 游标，再按 50 个一批 POST /cgi-bin/user/info/batchget 补资料；
 * 取关：由微信事件回调走 {@code FanSyncSupport#applyEvent}，不靠全量对比。
 * 私信：微信没有主动拉取粉丝消息的开放接口，收发由公众号事件回调 + 客服消息接口承载，
 * 因此不实现 {@code pullMessages}；回复走 POST /cgi-bin/message/custom/send。
 * <p>
 * 小程序拿不到关注者列表，接入时按 accountType 显式拒绝。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WechatPlatformAdapter implements PlatformAdapter {

    private static final String BASE_URL = "https://api.weixin.qq.com";
    private static final String PATH_TOKEN = "/cgi-bin/token";
    private static final String PATH_USER_GET = "/cgi-bin/user/get";
    private static final String PATH_USER_INFO_BATCHGET = "/cgi-bin/user/info/batchget";
    private static final String PATH_CUSTOM_SEND = "/cgi-bin/message/custom/send";

    /** 微信 batchget 单次上限 */
    private static final int USER_INFO_BATCH_SIZE = 50;
    /** 微信 token 有效期 7200 秒，提前 5 分钟过期 */
    private static final long TOKEN_SKEW_SECONDS = 300L;

    private final AccountTokenService accountTokenService;

    @Override
    public Account.Platform platform() {
        return Account.Platform.WECHAT;
    }

    @Override
    public boolean supported() {
        return true;
    }

    @Override
    public TokenDTO fetchToken(Account account) {
        checkWechatAccount(account);
        AccountTokenService.AccountTokenDTO cached = accountTokenService.getValid(account);
        if (cached != null) {
            return TokenDTO.builder()
                    .accessToken(cached.getAccessToken())
                    .tokenType(cached.getTokenType())
                    .expiresAt(cached.getExpiresAt())
                    .build();
        }

        Zssert.checkStringNotEmpty(account.getAppId(), ResultCode.INVALID_PARAMS, "微信 appId 未配置");
        Zssert.checkStringNotEmpty(account.getAppSecret(), ResultCode.INVALID_PARAMS, "微信 appSecret 未配置");
        String url = BASE_URL + PATH_TOKEN
                + "?grant_type=client_credential"
                + "&appid=" + encode(account.getAppId())
                + "&secret=" + encode(account.getAppSecret());
        Map<String, Object> body = parse(WechatHttpClient.get(url).body());
        checkError(body, "获取令牌");

        String accessToken = requireString(body, "access_token", "微信未返回 access_token");
        int expiresIn = body.get("expires_in") instanceof Number n
                ? n.intValue() : 7200;
        LocalDateTime expiresAt = LocalDateTime.now()
                .plusSeconds(Math.max(60L, expiresIn - TOKEN_SKEW_SECONDS));

        AccountTokenService.AccountTokenDTO saved = accountTokenService.upsert(
                AccountTokenService.UpsertReq.builder()
                        .accountId(account.getId())
                        .accessToken(accessToken)
                        .tokenType("Bearer")
                        .expiresAt(expiresAt)
                        .operator(WebOperator.SYS)
                        .build());
        return TokenDTO.builder()
                .accessToken(saved.getAccessToken())
                .tokenType(saved.getTokenType())
                .expiresAt(saved.getExpiresAt())
                .build();
    }

    @Override
    public FanPageDTO fetchFans(Account account, FanQuery query) {
        checkAccountType(account);
        String token = fetchToken(account).getAccessToken();
        String url = userGetUrl(token, query == null ? null : query.getCursor());
        Map<String, Object> body = parse(WechatHttpClient.get(url).body());

        // 微信可能提前撤销 token：清缓存并重取一次
        if (isTokenExpired(body)) {
            accountTokenService.revoke(account, WebOperator.SYS);
            token = fetchToken(account).getAccessToken();
            body = parse(WechatHttpClient.get(userGetUrl(token, query == null ? null : query.getCursor())).body());
        }
        checkError(body, "拉取粉丝列表");

        List<String> openids = extractOpenids(body);
        String nextCursor = str(body, "next_openid");
        List<FanDTO> fans = fetchUserDetails(token, openids);
        return FanPageDTO.builder()
                .fans(fans)
                .nextCursor(nextCursor)
                .hasMore(StringUtils.isNotBlank(nextCursor))
                .build();
    }

    @Override
    public ReplyResultDTO replyMessage(Account account, ReplyMessageCommand command) {
        checkWechatAccount(account);
        Zssert.checkNonNull(command, ResultCode.INVALID_PARAMS, "回复内容不能为空");
        Zssert.checkStringNotEmpty(command.getPlatformFanId(), ResultCode.INVALID_PARAMS, "接收方粉丝ID不能为空");
        Zssert.checkStringNotEmpty(command.getContent(), ResultCode.INVALID_PARAMS, "回复内容不能为空");
        // 富媒体客服消息要走素材 / 小程序额外接口，首版只开放文本
        Zssert.check(command.getMessageType() == null || command.getMessageType() == Message.MessageType.TEXT,
                ResultCode.INVALID_PARAMS, "微信客服消息目前仅支持文本");

        String url = BASE_URL + PATH_CUSTOM_SEND + "?access_token=" + encode(fetchToken(account).getAccessToken());
        Map<String, Object> payload = new HashMap<>();
        payload.put("touser", command.getPlatformFanId());
        payload.put("msgtype", "text");
        payload.put("text", Map.of("content", StringUtils.abbreviate(command.getContent(), 2048)));
        Map<String, Object> body = parse(WechatHttpClient.postJson(url, JsonUtil.toJsonString(payload)).body());

        // 微信可能提前撤销 token：清缓存并重取一次
        if (isTokenExpired(body)) {
            accountTokenService.revoke(account, WebOperator.SYS);
            url = BASE_URL + PATH_CUSTOM_SEND + "?access_token=" + encode(fetchToken(account).getAccessToken());
            body = parse(WechatHttpClient.postJson(url, JsonUtil.toJsonString(payload)).body());
        }
        checkError(body, "发送客服消息");
        return ReplyResultDTO.builder().platformMessageId(str(body, "msgid")).build();
    }

    /** user/get 只返回 openid，按 50 个一批调 batchget 补全昵称 / 头像 / unionId */
    private List<FanDTO> fetchUserDetails(String token, List<String> openids) {
        if (openids.isEmpty()) {
            return List.of();
        }
        List<FanDTO> fans = new ArrayList<>();
        String url = BASE_URL + PATH_USER_INFO_BATCHGET + "?access_token=" + encode(token);
        for (List<String> batch : Lists.partition(openids, USER_INFO_BATCH_SIZE)) {
            List<Map<String, String>> userList = batch.stream()
                    .map(openid -> Map.of("openid", openid))
                    .toList();
            Map<String, Object> body = parse(WechatHttpClient.postJson(url,
                    JsonUtil.toJsonString(Map.of("user_list", userList))).body());
            checkError(body, "获取粉丝资料");
            if (body.get("user_info_list") instanceof List<?> infoList) {
                for (Object item : infoList) {
                    if (item instanceof Map<?, ?> info) {
                        FanDTO fan = toFan(info);
                        if (fan != null) {
                            fans.add(fan);
                        }
                    }
                }
            }
        }
        return fans;
    }

    private static FanDTO toFan(Map<?, ?> info) {
        String openid = str(info, "openid");
        if (StringUtils.isBlank(openid)) {
            return null;
        }
        // 已取关的用户 batchget 仍可能返回，交给事件入口维护状态，这里不写入
        if (info.get("subscribe") instanceof Number n && n.intValue() != 1) {
            return null;
        }
        LocalDateTime followTime = info.get("subscribe_time") instanceof Number n
                ? LocalDateTime.ofInstant(Instant.ofEpochSecond(n.longValue()), ZoneId.systemDefault())
                : null;
        return FanDTO.builder()
                .platformFanId(openid)
                .unionId(StringUtils.abbreviate(str(info, "unionid"), 128))
                .nickname(StringUtils.abbreviate(str(info, "nickname"), 128))
                .avatarUrl(StringUtils.abbreviate(str(info, "headimgurl"), 512))
                .followTime(followTime)
                .ext(Map.of("subscribeScene", StringUtils.defaultString(str(info, "subscribe_scene"))))
                .build();
    }

    private static String userGetUrl(String token, String cursor) {
        return BASE_URL + PATH_USER_GET + "?access_token=" + encode(token)
                + "&next_openid=" + encode(StringUtils.defaultString(cursor));
    }

    @SuppressWarnings("unchecked")
    private static List<String> extractOpenids(Map<String, Object> body) {
        if (!(body.get("data") instanceof Map<?, ?> data)
                || !(data.get("openid") instanceof List<?> list)) {
            return List.of();
        }
        return ((List<String>) list).stream()
                .filter(StringUtils::isNotBlank)
                .toList();
    }

    private static void checkAccountType(Account account) {
        Zssert.check(account.getAccountType() == Account.AccountType.SERVICE_ACCOUNT
                        || account.getAccountType() == Account.AccountType.OFFICIAL_ACCOUNT,
                ResultCode.INVALID_PARAMS, "微信粉丝同步仅支持服务号与公众号");
    }

    /** 令牌与客服消息对小程序 / 服务号 / 公众号均可用，粉丝列表仅后两者支持 */
    private static void checkWechatAccount(Account account) {
        Zssert.check(account.getAccountType() == Account.AccountType.MINI_PROGRAM
                        || account.getAccountType() == Account.AccountType.SERVICE_ACCOUNT
                        || account.getAccountType() == Account.AccountType.OFFICIAL_ACCOUNT,
                ResultCode.INVALID_PARAMS, "仅支持微信小程序 / 服务号 / 公众号");
    }

    private static Map<String, Object> parse(String body) {
        if (StringUtils.isBlank(body)) {
            throw ResultCode.NETWORK_FAILURE.toException("微信返回空报文");
        }
        try {
            return JsonUtil.toMap(body);
        } catch (Exception e) {
            throw ResultCode.NETWORK_FAILURE.toException("微信响应解析失败: %s", e.getMessage());
        }
    }

    private static void checkError(Map<String, Object> body, String api) {
        Object errcode = body.get("errcode");
        if (errcode == null || !(errcode instanceof Number n) || n.intValue() == 0) {
            return;
        }
        int code = n.intValue();
        String msg = str(body, "errmsg");
        if (code == 45009 || code == 45011) {
            throw ResultCode.OPERATE_TOO_FREQUENTLY.toException("微信%s触发限流[%s]: %s", api, code, msg);
        }
        throw ResultCode.NETWORK_FAILURE.toException("微信%s失败[%s]: %s", api, code, msg);
    }

    private static boolean isTokenExpired(Map<String, Object> body) {
        Object errcode = body.get("errcode");
        if (!(errcode instanceof Number n)) {
            return false;
        }
        int code = n.intValue();
        return code == 40001 || code == 42001 || code == 42007;
    }

    private static String requireString(Map<String, Object> body, String key, String message) {
        String value = str(body, key);
        Zssert.checkStringNotEmpty(value, ResultCode.NETWORK_FAILURE, message);
        return value;
    }

    private static String str(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
