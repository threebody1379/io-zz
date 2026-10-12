package io.zz.gateway.filter;

import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.common.web.ZzHeaders;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Optional;

@Component
public class TraceFilter implements GlobalFilter, Ordered {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {

        String traceId = Optional.ofNullable(exchange.getRequest().getHeaders()
                        .getFirst(ZzHeaders.TRACE_ID.getHeader()))
                .orElseGet(UUIDBuilder::generateShortUuid);
        ServerHttpRequest request = exchange.getRequest().mutate()
                .header(ZzHeaders.TRACE_ID.getHeader(), traceId)
                .build();
        exchange.getResponse().getHeaders().set(ZzHeaders.TRACE_ID.getHeader(), traceId);

        return chain.filter(exchange.mutate().request(request).build());
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
