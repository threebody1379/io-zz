package io.zz.ecs.pay.controller.channel.alipay;

import io.zz.ecs.pay.controller.channel.PayCallbackHandler;
import io.zz.ecs.pay.entity.PayChannel;
import io.zz.support.web.context.IgnoreAuth;
import io.zz.support.web.response.IgnoreResponseWrapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 支付宝异步通知入口：{@code POST /pay/callback/alipay/{channelCode}}。
 * <p>
 * 渠道后台配置的 notify_url 形如 {@code https://<host>/pay/callback/alipay/alipay-face}。
 * <p>
 * 应答协议（支付宝开放平台）：HTTP 200 且响应体为 {@code success} 才算处理成功；
 * 返回其它内容支付宝会按 25 小时内的策略重投，因此失败返回 {@code failure}（HTTP 仍为 200）。
 * <p>
 * 两个注解缺一不可：
 * <ul>
 *     <li>{@code @IgnoreAuth}：支付宝不带我方令牌，网关 {@code ignore-auth-paths} 也已放行该路径，
 *         缺少本注解会被 {@code ZzContextInterceptor} 拦成 TOKEN_EXPIRED；</li>
 *     <li>{@code @IgnoreResponseWrapper}：{@code ResponseWrapperAdvice} 默认会把 String 包成
 *         {@code ApiResp} 并强制改写 Content-Type 为 JSON，导致响应体变成
 *         {@code {"code":0,...,"data":"success"}}，支付宝恒判失败并持续重投。</li>
 * </ul>
 */
@RestController
@RequestMapping("/pay/callback/alipay")
@RequiredArgsConstructor
public class AlipayPayCallbackController {

    private static final String ACK_SUCCESS = "success";
    private static final String ACK_FAILURE = "failure";

    private final PayCallbackHandler payCallbackHandler;

    @PostMapping("/{channelCode}")
    @IgnoreAuth
    @IgnoreResponseWrapper
    public ResponseEntity<String> callback(@PathVariable String channelCode,
                                         @RequestHeader Map<String, String> headers,
                                         @RequestBody(required = false) String body,
                                         HttpServletRequest request) {
        PayCallbackHandler.CallbackResult result = payCallbackHandler.handle(
                PayChannel.Type.ALIPAY, channelCode, headers, body, request.getRemoteAddr());
        // 支付宝不看 HTTP 状态码，只看响应体是否为 success
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_PLAIN)
                .body(result.success() ? ACK_SUCCESS : ACK_FAILURE);
    }
}
