package io.zz.sns.im.ws;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class ImWebSocketConfig implements WebSocketConfigurer {

    private final ImWebSocketHandler handler;
    private final ImHandshakeInterceptor interceptor;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // Origin 由 ImHandshakeInterceptor 按配置校验，这里放开 Spring 自带的 Origin 检查
        registry.addHandler(handler, "/im/ws")
                .addInterceptors(interceptor)
                .setAllowedOrigins("*");
    }
}
