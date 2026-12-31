package io.zz.ecs.pay.support;

import io.zz.ecs.pay.channel.PayChannelProcessor;
import lombok.Getter;
import org.springframework.util.StringUtils;

/**
 * 渠道请求日志采集器：以 {@link PayChannelProcessor.LogWriter} 回调的形式，
 * 由渠道适配器填充 path / request / response，业务侧在 finally 里落库。
 * <p>
 * 参考 big-insurance 保单推送的 RequestLog / LogWriter 写法：适配器只管写日志，
 * 落库时机与状态判定由调用方（Service）掌握。
 */
@Getter
public class PayRequestLogger implements PayChannelProcessor.LogWriter {

    /** 敏感字段掩码 */
    private static final String MASKED = "****";

    /** 渠道接口路径 */
    private String path;

    /** HTTP 方法（GET / POST） */
    private String method;

    /** 我方请求报文 */
    private String request;

    /** 渠道响应报文 */
    private String response;

    @Override
    public void path(String path) {
        this.path = path;
    }

    @Override
    public void method(String method) {
        this.method = method;
    }

    @Override
    public void request(String request) {
        this.request = request;
    }

    @Override
    public void response(String response) {
        this.response = response;
    }

    /**
     * 敏感信息脱敏：把已采集报文中的明文（如用户付款码 authCode）替换为掩码。
     * <p>
     * 适配器应自行脱敏，此处作为调用方兜底，确保敏感信息不随日志落库。
     */
    public void mask(String secret) {
        if (!StringUtils.hasText(secret) || MASKED.equals(secret)) {
            return;
        }
        this.request = maskText(request, secret);
        this.response = maskText(response, secret);
    }

    private static String maskText(String text, String secret) {
        return text == null ? null : text.replace(secret, MASKED);
    }
}
