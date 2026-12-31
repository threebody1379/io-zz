package io.zz.sns.im.ws;

import io.zz.sns.im.ImProperties;
import io.zz.sns.im.service.WsTicketService;
import io.zz.support.common.web.context.ZzAccount;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class ImHandshakeInterceptor implements HandshakeInterceptor {

    public static final String ACCOUNT_ATTR = "imAccount";

    private final WsTicketService ticketService;
    private final ImProperties properties;

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        String origin = request.getHeaders().getFirst(HttpHeaders.ORIGIN);
        List<String> allowed = properties.getAllowedOrigins();
        if (!allowed.contains("*") && (origin == null || !allowed.contains(origin))) {
            response.setStatusCode(HttpStatus.FORBIDDEN);
            return false;
        }

        String ticket = UriComponentsBuilder.fromUri(request.getURI())
                .build().getQueryParams().getFirst("ticket");
        ZzAccount account = ticketService.consume(ticket);
        if (account == null) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
        attributes.put(ACCOUNT_ATTR, account);
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
    }
}
