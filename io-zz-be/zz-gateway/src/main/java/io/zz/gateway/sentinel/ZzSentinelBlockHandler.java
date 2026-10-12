package io.zz.gateway.sentinel;

import com.alibaba.csp.sentinel.adapter.gateway.sc.callback.BlockRequestHandler;
import com.alibaba.csp.sentinel.slots.block.authority.AuthorityException;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeException;
import com.alibaba.csp.sentinel.slots.block.flow.FlowException;
import com.alibaba.csp.sentinel.slots.block.flow.param.ParamFlowException;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.web.resp.ApiResp;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.server.ServerResponse;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Sentinel 拦截（限流 / 熔断 / 系统保护 / 热点参数）后的统一响应。
 * <p>
 * SCA 的自动配置会接管容器中 {@link BlockRequestHandler} 类型的 bean 并注册到
 * {@code GatewayCallbackManager}，因此这里无需手动注册；只要不配置
 * {@code spring.cloud.sentinel.scg.fallback}，该实现就是最终生效的响应。
 * <p>
 * 响应形态与 {@code ZzAuthFilter} 保持一致：HTTP 200 + 统一 {@link ApiResp}，前端仍按 code 判断。
 * 不直接回 429/503 是因为网关已有跨域与统一响应约定，4xx/5xx 会让前端拦截器拿不到响应体。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ZzSentinelBlockHandler implements BlockRequestHandler {

    private final AppRuntime appRuntime;

    @Override
    public Mono<ServerResponse> handleRequest(ServerWebExchange exchange, Throwable ex) {
        ResultCode resultCode = resolveResultCode(ex);
        log.warn("sentinel 拦截请求, path = {}, rule = {}, code = {}",
                exchange.getRequest().getURI().getPath(), ex.getClass().getSimpleName(), resultCode.getCode());

        ApiResp<Void> body = ApiResp.error(appRuntime, resultCode.getCode(), resultCode.getMsg());
        ServerResponse.BodyBuilder builder = ServerResponse.status(HttpStatus.OK)
                .contentType(MediaType.APPLICATION_JSON);
        // 直接写出响应不会经过 CorsWebFilter，需要自己补齐跨域头，否则浏览器读不到响应体
        String origin = exchange.getRequest().getHeaders().getOrigin();
        if (StringUtils.hasText(origin)) {
            builder.header(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin)
                    .header(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true")
                    .header(HttpHeaders.VARY, HttpHeaders.ORIGIN);
        }
        return builder.bodyValue(body);
    }

    /**
     * 按拦截类型映射业务错误码：限流提示"操作过于频繁"，熔断提示"内部网络错误"，系统保护按系统异常提示
     */
    private ResultCode resolveResultCode(Throwable ex) {
        if (ex instanceof DegradeException) {
            return ResultCode.NETWORK_FAILURE;
        }
        if (ex instanceof FlowException || ex instanceof ParamFlowException) {
            return ResultCode.OPERATE_TOO_FREQUENTLY;
        }
        if (ex instanceof AuthorityException) {
            return ResultCode.TOKEN_INVALID;
        }
        return ResultCode.RUNTIME_EXCEPTION;
    }
}
