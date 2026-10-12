package io.zz.infra.sms.provider.aliyun;

import com.aliyun.dysmsapi20170525.Client;
import com.aliyun.dysmsapi20170525.models.SendBatchSmsRequest;
import com.aliyun.dysmsapi20170525.models.SendBatchSmsResponse;
import com.aliyun.teaopenapi.models.Config;
import io.zz.infra.sms.entity.SmsProvider;
import io.zz.infra.sms.provider.SenderProvider;
import io.zz.infra.sms.provider.SenderProvider.SendResp.SendRespItem;
import io.zz.infra.sms.utils.MobileUtils;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.springframework.beans.factory.config.BeanDefinition.SCOPE_PROTOTYPE;

/**
 * 阿里云短信供应商实现（dysmsapi 2017-05-25，对应 {@code SmsProvider.SmsProviderType.ALIYUN}，配置见 {@code SmsProvider.AliyunConfig}）。
 * <p>
 * 阿里云短信必须走审核通过的「签名 + 模板」：签名与模板编码均绑定在模板上，随消息透传
 * （{@code SmsTemplate.providers[].signName / msgCode}，发送时经 {@code SendReq.signName / msgCode} 传入，
 * 因此不同模板可用不同签名），模板变量取 {@code contentParams}。
 * <p>
 * 通过 {@code SendBatchSms} 批量发送（单批上限 100 个手机号，超过自动分片；发送成功仅代表提交成功，
 * 送达与否以运营商回执为准）。仅支持中国大陆手机号，国际号码直接标记失败，交由降级链路处理。
 * <p>
 * prototype 作用域：每个供应商配置（sms_provider 记录）都会从容器取一个独立实例，
 * 避免多个供应商共享同一份 init 配置。
 */
@Slf4j
@Scope(value = SCOPE_PROTOTYPE)
@Component
public class AliyunSenderProvider implements SenderProvider {

    /**
     * 阿里云短信服务接入点（中国大陆）
     */
    private static final String DEFAULT_ENDPOINT = "dysmsapi.aliyuncs.com";

    /**
     * SendBatchSms 单批手机号上限
     */
    private static final int MAX_BATCH_SIZE = 100;


    private Client client;

    @Override
    public void init(Map<String, Object> providerConfig) {
        SmsProvider.AliyunConfig config = JsonUtil.convert(providerConfig, SmsProvider.AliyunConfig.class);
        Zssert.checkNonNull(config, "配置不能为空");
        Zssert.checkStringNotEmpty(config.getAccessKeyId(), "AccessKeyId不能为空");
        Zssert.checkStringNotEmpty(config.getAccessKeySecret(), "AccessKeySecret不能为空");
        String endpoint = StringUtils.defaultIfBlank(config.getEndpoint(), DEFAULT_ENDPOINT);
        try {
            Config teaConfig = new Config()
                    .setAccessKeyId(config.getAccessKeyId())
                    .setAccessKeySecret(config.getAccessKeySecret());
            teaConfig.endpoint = endpoint;
            client = new Client(teaConfig);
        } catch (Exception e) {
            throw ResultCode.RUNTIME_EXCEPTION.toException("初始化阿里云短信错误");
        }
        log.info("[aliyun] init aliyun sms provider, endpoint = {}", endpoint);
    }

    @Override
    public SendResp send(SendReq message) {
        Client smsClient = requireClient();
        // 阿里云短信必须走「签名 + 模板」：均取自模板 providers（signName / msgCode）
        String signName = message.getSignName();
        Zssert.checkStringNotEmpty(signName, "阿里云短信缺少签名(signName)，请确认模板 providers 已配置 signName");
        String templateCode = message.getMsgCode();
        Zssert.checkStringNotEmpty(templateCode, "阿里云短信缺少供应商模板编码(msgCode)，请确认模板 providers 已配置 msgCode");

        List<String> mobiles = Optional.ofNullable(message.getMobiles()).orElse(List.of());
        if (mobiles.isEmpty()) {
            return SendResp.builder().success(true).items(List.of()).build();
        }

        // 号码规范化并分类：仅支持中国大陆手机号
        List<MobileEntry> supported = new ArrayList<>(mobiles.size());
        List<SendRespItem> items = new ArrayList<>(mobiles.size());
        for (String mobile : mobiles) {
            MobileUtils.MobileParseResult parse = MobileUtils.parseMobile(mobile);
            if (parse == null || !parse.isValid()) {
                items.add(failItem(mobile, "非法的手机号: " + mobile));
                continue;
            }
            if (!MobileUtils.CHINA_COUNTRY_CODE.equals(parse.getCountryCode())) {
                items.add(failItem(mobile, "阿里云短信暂不支持国际号码: " + mobile));
                continue;
            }
            supported.add(new MobileEntry(mobile, parse.getPureMobile()));
        }

        // 分片发送（每批最多 100 个），逐片独立结算，单片失败不影响其它已成功片
        Map<String, Object> contentParams = message.getContentParams();
        for (int from = 0; from < supported.size(); from += MAX_BATCH_SIZE) {
            List<MobileEntry> chunk = supported.subList(from, Math.min(supported.size(), from + MAX_BATCH_SIZE));
            try {
                SendBatchSmsRequest request = new SendBatchSmsRequest()
                        .setPhoneNumberJson(JsonUtil.toJsonString(chunk.stream().map(MobileEntry::pure).toList()))
                        .setSignNameJson(JsonUtil.toJsonString(chunk.stream().map(e -> signName).toList()))
                        .setTemplateCode(templateCode);
                if (!CollectionUtils.isEmpty(contentParams)) {
                    request.setTemplateParamJson(JsonUtil.toJsonString(chunk.stream().map(e -> contentParams).toList()));
                }
                SendBatchSmsResponse response = smsClient.sendBatchSms(request);

                boolean ok = response.getBody() != null && "OK".equals(response.getBody().getCode());
                String error = ok ? null : errorOf(response);
                if (!ok) {
                    log.warn("[aliyun] send sms batch rejected, batchId={}, error={}, requestId={}",
                            message.getBatchId(), error, response == null || response.getBody() == null ? null : response.getBody().getRequestId());
                }
                String bizId = ok && response.getBody() != null ? response.getBody().getBizId() : null;
                for (MobileEntry entry : chunk) {
                    items.add(SendRespItem.builder()
                            .mobile(entry.raw())
                            .success(ok)
                            .error(error)
                            .bizId(bizId)
                            .build());
                }
            } catch (Exception e) {
                log.error("[aliyun] send sms failed, batchId={}, mobiles={}, error={}",
                        message.getBatchId(), chunk.stream().map(MobileEntry::raw).toList(), e.getMessage(), e);
                for (MobileEntry entry : chunk) {
                    items.add(failItem(entry.raw(), StringUtils.defaultString(e.getMessage(), "发送异常")));
                }
            }
        }

        boolean allOk = items.stream().allMatch(e -> Boolean.TRUE.equals(e.getSuccess()));
        return SendResp.builder()
                .success(allOk)
                .error(allOk ? null : "部分短信发送失败")
                .items(items)
                .build();
    }


    private Client requireClient() {
        if (client == null) {
            throw new IllegalStateException("AliyunSmsProvider 未初始化，请先调用 init()");
        }
        return client;
    }

    private static String errorOf(SendBatchSmsResponse response) {
        if (response == null || response.getBody() == null) {
            return "阿里云短信发送失败";
        }
        return response.getBody().getCode() + ":" + StringUtils.defaultString(response.getBody().getMessage(), "发送失败");
    }

    private static SendRespItem failItem(String mobile, String error) {
        return SendRespItem.builder()
                .mobile(mobile)
                .success(false)
                .error(error)
                .build();
    }

    /**
     * 原始手机号（回执结算按此匹配）与纯大陆号码（发送用）的绑定。
     */
    private record MobileEntry(String raw, String pure) {
    }
}
