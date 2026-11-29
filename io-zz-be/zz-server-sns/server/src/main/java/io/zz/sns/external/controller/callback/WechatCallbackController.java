package io.zz.sns.external.controller.callback;

import io.zz.sns.external.dao.AccountMapper;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.Message;
import io.zz.sns.external.entity.config.WechatAccountConfig;
import io.zz.sns.external.service.FanSyncSupport;
import io.zz.sns.external.service.MessageSyncSupport;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.mybatisplus.plugins.tenant.CrossTenantQuery;
import io.zz.support.web.response.IgnoreResponseWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RestController;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * 微信公众号 / 服务号事件回调：关注 / 取消关注是取关状态的唯一来源；
 * 普通消息（文本 / 图片 / 语音 / 视频 / 链接）走私信落库，是微信私信的唯一接收入口。
 * <p>
 * 公众平台配置服务器地址时带 accountId 参数，例如：
 * {@code https://gateway/sns/wechat/event?accountId=1}；
 * 该路径为外部回调，需在网关放白名单（不经过登录鉴权）。
 */
@Slf4j
@RestController
@RequestMapping("/wechat/event")
@RequiredArgsConstructor
public class WechatCallbackController {

    private final AccountMapper accountMapper;
    private final FanSyncSupport fanSyncSupport;
    private final MessageSyncSupport messageSyncSupport;

    /** 服务器配置验证：微信带 echostr 来确认归属；必须返回 echostr 明文，不能被全局响应包装 */
    @IgnoreResponseWrapper
    @GetMapping(produces = "text/plain;charset=UTF-8")
    public String verify(@RequestParam Long accountId,
                         @RequestParam String signature,
                         @RequestParam String timestamp,
                         @RequestParam String nonce,
                         @RequestParam String echostr) {
        Account account = loadAccount(accountId);
        Zssert.isTrue(checkSignature(callbackToken(account), timestamp, nonce, signature),
                ResultCode.INVALID_PARAMS, "微信事件验签失败");
        return echostr;
    }

    /** 事件推送：处理订阅 / 取消订阅与用户消息，其余事件直接回 success */
    @IgnoreResponseWrapper
    @PostMapping(consumes = "text/xml", produces = "text/plain;charset=UTF-8")
    public String onEvent(@RequestParam Long accountId,
                          @RequestParam String signature,
                          @RequestParam String timestamp,
                          @RequestParam String nonce,
                          @RequestBody String xml) {
        Account account = loadAccount(accountId);
        Zssert.isTrue(checkSignature(callbackToken(account), timestamp, nonce, signature),
                ResultCode.INVALID_PARAMS, "微信事件验签失败");

        Map<String, String> fields = parseXml(xml);
        String event = fields.get("Event");
        String openid = fields.get("FromUserName");
        if (openid == null || openid.isBlank()) {
            return "success";
        }
        if ("subscribe".equalsIgnoreCase(event) || "SCAN".equalsIgnoreCase(event)) {
            fanSyncSupport.applyEvent(FanSyncSupport.FanEventReq.builder()
                    .accountId(account.getId())
                    .platformFanId(openid)
                    .followed(true)
                    .operator(WebOperator.SYS)
                    .build());
        } else if ("unsubscribe".equalsIgnoreCase(event)) {
            fanSyncSupport.applyEvent(FanSyncSupport.FanEventReq.builder()
                    .accountId(account.getId())
                    .platformFanId(openid)
                    .followed(false)
                    .operator(WebOperator.SYS)
                    .build());
        }

        // 微信没有主动拉取消息的开放接口，所有用户消息都从回调入本地私信表
        String msgType = fields.get("MsgType");
        if (StringUtils.isNotBlank(msgType) && !"event".equalsIgnoreCase(msgType)) {
            messageSyncSupport.applyIncoming(MessageSyncSupport.IncomingMessageReq.builder()
                    .accountId(account.getId())
                    // 微信私信没有独立会话 ID，用对端 openid 作为平台会话 ID
                    .platformConversationId(openid)
                    .platformFanId(openid)
                    .platformMessageId(fields.get("MsgId"))
                    .messageType(toMessageType(msgType))
                    .content(toMessageContent(fields, msgType))
                    .sendTime(toLocalDateTime(fields.get("CreateTime")))
                    .ext(new HashMap<>(fields))
                    .operator(WebOperator.SYS)
                    .build());
        }
        return "success";
    }

    /** 无登录上下文：跨租户按 id 取账号，并校验平台与类型 */
    private Account loadAccount(Long accountId) {
        Account account = CrossTenantQuery.call(() -> accountMapper.selectById(accountId));
        Zssert.checkNonNull(account, ResultCode.ENTITY_NOT_FOUND, "账号不存在");
        Zssert.check(account.getPlatform() == Account.Platform.WECHAT,
                ResultCode.INVALID_PARAMS, "仅支持微信账号事件");
        return account;
    }

    private static String callbackToken(Account account) {
        WechatAccountConfig config = account.getConfig() == null
                ? null : JsonUtil.convert(account.getConfig(), WechatAccountConfig.class);
        String token = config == null ? null : config.getCallbackToken();
        Zssert.checkStringNotEmpty(token, ResultCode.INVALID_PARAMS, "微信事件回调 token 未配置");
        return token;
    }

    private static boolean checkSignature(String token, String timestamp, String nonce, String signature) {
        if (timestamp == null || nonce == null || signature == null) {
            return false;
        }
        try {
            String[] parts = { token, timestamp, nonce };
            Arrays.sort(parts);
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] bytes = digest.digest(String.join("", parts).getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                builder.append(String.format("%02x", b & 0xff));
            }
            return builder.toString().equalsIgnoreCase(signature);
        } catch (Exception e) {
            log.warn("微信事件验签异常", e);
            return false;
        }
    }

    private static Message.MessageType toMessageType(String msgType) {
        return switch (msgType.toLowerCase(java.util.Locale.ROOT)) {
            case "text" -> Message.MessageType.TEXT;
            case "image" -> Message.MessageType.IMAGE;
            case "voice" -> Message.MessageType.VOICE;
            case "video" -> Message.MessageType.VIDEO;
            case "link" -> Message.MessageType.LINK;
            default -> Message.MessageType.OTHER;
        };
    }

    /** 富媒体只保留可展示的链接 / 描述，原始 XML 字段仍完整存 ext */
    private static String toMessageContent(Map<String, String> fields, String msgType) {
        return switch (msgType.toLowerCase(java.util.Locale.ROOT)) {
            case "text" -> fields.get("Content");
            case "image" -> fields.get("PicUrl");
            case "voice" -> StringUtils.defaultIfBlank(fields.get("Recognition"), fields.get("MediaId"));
            case "video" -> StringUtils.defaultIfBlank(fields.get("Title"), fields.get("MediaId"));
            case "link" -> StringUtils.defaultIfBlank(fields.get("Url"), fields.get("Title"));
            default -> fields.get("Event");
        };
    }

    private static LocalDateTime toLocalDateTime(String epochSeconds) {
        try {
            return LocalDateTime.ofInstant(Instant.ofEpochSecond(Long.parseLong(epochSeconds)),
                    ZoneId.systemDefault());
        } catch (Exception e) {
            return LocalDateTime.now();
        }
    }

    /** 微信事件 XML 只有一层简单节点，用 JDK DOM 解析并禁用外部实体 */
    private static Map<String, String> parseXml(String xml) {
        Map<String, String> fields = new HashMap<>();
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            var nodes = factory.newDocumentBuilder()
                    .parse(new org.xml.sax.InputSource(new StringReader(xml)))
                    .getDocumentElement().getChildNodes();
            for (int i = 0; i < nodes.getLength(); i++) {
                var node = nodes.item(i);
                if (node.getNodeType() == org.w3c.dom.Node.ELEMENT_NODE) {
                    fields.put(node.getNodeName(), node.getTextContent());
                }
            }
        } catch (Exception e) {
            log.warn("微信事件 XML 解析失败", e);
        }
        return fields;
    }
}
