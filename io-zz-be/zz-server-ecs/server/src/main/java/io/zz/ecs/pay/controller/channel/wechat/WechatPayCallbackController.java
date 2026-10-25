package io.zz.ecs.pay.controller.channel.wechat;

import io.zz.ecs.pay.controller.channel.PayCallbackHandler;
import io.zz.ecs.pay.entity.PayChannel;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.web.context.IgnoreAuth;
import io.zz.support.web.response.IgnoreResponseWrapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 微信支付回调入口：{@code POST /pay/callback/wechat/{channelCode}}。
 * <p>
 * 渠道后台配置的 notify_url 形如 {@code https://<host>/pay/callback/wechat/wxpay-mini}。
 * <p>
 * 应答协议（微信 APIv3）：HTTP 200 + {@code {"code":"SUCCESS"}} 表示已处理；
 * 返回非 200 或 {@code code != SUCCESS} 时微信会按策略重投，因此处理失败一律返回 500。
 * <p>
 * 两个注解缺一不可：
 * <ul>
 *     <li>{@code @IgnoreAuth}：微信不带我方令牌，网关 {@code ignore-auth-paths} 也已放行该路径，
 *         缺少本注解会被 {@code ZzContextInterceptor} 拦成 TOKEN_EXPIRED；</li>
 *     <li>{@code @IgnoreResponseWrapper}：{@code ResponseWrapperAdvice} 默认会把 String 包成
 *         {@code ApiResp}，导致响应体变成 {@code {"code":0,...,"data":"{\"code\":\"SUCCESS\"}"}}，
 *         微信恒判应答非法并持续重投。</li>
 * </ul>
 */
@RestController
@RequestMapping("/pay/callback/wechat")
@RequiredArgsConstructor
public class WechatPayCallbackController {

    private final PayCallbackHandler payCallbackHandler;

    @PostMapping("/{channelCode}")
    @IgnoreAuth
    @IgnoreResponseWrapper
    public ResponseEntity<String> callback(@PathVariable String channelCode,
                                         @RequestHeader Map<String, String> headers,
                                         @RequestBody(required = false) String body,
                                         HttpServletRequest request) {
        PayCallbackHandler.CallbackResult result = payCallbackHandler.handle(
                PayChannel.Type.WECHAT, channelCode, headers, body, request.getRemoteAddr());
        return result.success()
                ? ack(HttpStatus.OK, "SUCCESS", "成功")
                : ack(HttpStatus.INTERNAL_SERVER_ERROR, "FAIL", result.message());
    }

    /**
     * 微信要求 JSON 应答：code 为 SUCCESS / FAIL。
     */
    private ResponseEntity<String> ack(HttpStatus status, String code, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("message", Optional.ofNullable(message).orElse(""));
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(JsonUtil.toJsonString(body));
    }
}
