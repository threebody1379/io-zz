package io.zz.gateway.filter;

import io.zz.gateway.config.GatewayProperties;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.ZzHeaders;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.support.common.web.resp.ApiResp;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 鉴权过滤器：等价于业务服务里的 {@code ZzContextInterceptor}，但运行在 WebFlux 上并前置到网关统一处理。
 * <p>
 * 处理流程：
 * <ol>
 *     <li>解析 {@code Authorization: Bearer <accessToken>} 得到 {@link ZzAccount}（验签、过期校验由 jjwt 完成）；</li>
 *     <li>令牌类型必须是 ACCESS，刷新令牌不能访问业务接口；</li>
 *     <li>没有合法令牌时，匿名路径放行，其它路径直接回 {@code TOKEN_EXPIRED}；</li>
 *     <li>把账户以 base64 编码写入 {@code Zz-Account} 头下发给业务服务（下游 ZzContextInterceptor
 *         headerMode=ALL 时会优先读取该头，从而不再重复解析 JWT），同时写入 {@code Zz-Servername}。</li>
 * </ol>
 * 安全要点：客户端自带的三类内部头一律先剥离再注入，否则可以直接伪造身份 / 调用方 / 数据隔离范围绕过鉴权。
 */
@Slf4j
@Component
public class ZzAuthFilter implements GlobalFilter, Ordered {

    private static final String HEADER_ACCOUNT = ZzHeaders.ZZ_ACCOUNT_HEADER.getHeader();
    private static final String HEADER_SERVER = ZzHeaders.ZZ_SERVER_HEADER.getHeader();
    private static final String HEADER_DATA_ISOLATION = ZzHeaders.ZZ_DATA_ISOLATION.getHeader();

    private final GatewayProperties gatewayProperties;
    private final AppRuntime appRuntime;
    private final List<PathPattern> ignoreAuthPatterns;

    public ZzAuthFilter(GatewayProperties gatewayProperties, AppRuntime appRuntime) {
        this.gatewayProperties = gatewayProperties;
        this.appRuntime = appRuntime;
        PathPatternParser parser = PathPatternParser.defaultInstance;
        this.ignoreAuthPatterns = gatewayProperties.getAuth().getIgnoreAuthPaths().stream()
                .map(parser::parse)
                .toList();
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        // 预检请求不携带凭证，直接放行，避免浏览器跨域被拦
        if (HttpMethod.OPTIONS.equals(request.getMethod())) {
            return chain.filter(exchange);
        }

        ZzAccount account;
        try {
            account = ZzAccount.ofJwtAuthorization(request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION), gatewayProperties.getAuth().buildSecretKey());
        } catch (BusinessException e) {
            log.debug("拒绝请求, path = {}, code = {}, msg = {}", request.getURI().getPath(), e.getCode(), e.getMsg());
            return writeError(exchange, e.getCode(), e.getMsg());
        }

        if (account == null && !isIgnoreAuth(request)) {
            return writeError(exchange, ResultCode.TOKEN_EXPIRED);
        }

        ZzAccount finalAccount = account;
        ServerHttpRequest mutatedRequest = request.mutate()
                .headers(headers -> {
                    headers.remove(HEADER_ACCOUNT);
                    headers.remove(HEADER_SERVER);
                    headers.remove(HEADER_DATA_ISOLATION);
                    if (finalAccount != null) {
                        headers.set(HEADER_ACCOUNT, ZzHeaders.ZZ_ACCOUNT_HEADER.encode(finalAccount));
                    }
                    headers.set(HEADER_SERVER, appRuntime.getServername());
                })
                .build();

        return chain.filter(exchange.mutate().request(mutatedRequest).build());
    }

    private boolean isIgnoreAuth(ServerHttpRequest request) {
        var path = request.getPath().pathWithinApplication();
        return ignoreAuthPatterns.stream().anyMatch(pattern -> pattern.matches(path));
    }

    private Mono<Void> writeError(ServerWebExchange exchange, ResultCode resultCode) {
        return writeError(exchange, resultCode.getCode(), resultCode.getMsg());
    }

    /**
     * 鉴权失败直接回统一响应体：HTTP 200 + 业务错误码，与下游 WebExceptionHandler 的表现一致，
     * 前端仍按 code 判断；同时补齐 CORS 头，否则浏览器跨域拿不到响应体。
     */
    private Mono<Void> writeError(ServerWebExchange exchange, String code, String msg) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.OK);
        HttpHeaders headers = response.getHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String origin = exchange.getRequest().getHeaders().getOrigin();
        if (StringUtils.hasText(origin)) {
            headers.set(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin);
            headers.set(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true");
            headers.add(HttpHeaders.VARY, HttpHeaders.ORIGIN);
        }
        ApiResp<Void> body = ApiResp.error(appRuntime, code, msg);
        DataBuffer buffer = response.bufferFactory()
                .wrap(JsonUtil.toJsonString(body).getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        // 紧跟 TraceFilter（HIGHEST_PRECEDENCE）之后，保证失败响应也带 traceId，
        // 且早于 Gateway 的转发类过滤器
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}
