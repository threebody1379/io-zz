package io.zz.support.web.response;

import io.zz.support.common.web.resp.ApiResp;
import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;

@RestControllerAdvice
public class ResponseWrapperAdvice implements ResponseBodyAdvice<Object> {

    private final Set<String> ignorePackages;
    private static final Set<Class<?>> WRAPPER_CLASS = Set.of(Boolean.class,
            Byte.class,
            Short.class,
            Integer.class,
            Long.class,
            Double.class,
            BigDecimal.class,
            Float.class,
            Character.class,
            String.class);

    public ResponseWrapperAdvice(Set<String> ignorePackages) {
        this.ignorePackages = Optional.ofNullable(ignorePackages).orElse(Set.of());
    }

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        String handlerClass = returnType.getContainingClass().getName();
        if (ignorePackages.stream().anyMatch(handlerClass::startsWith)) {
            return false;
        }
        // 方法没有IgnoreRestControllerResponseAdvice注解，且response不是ResponseResult类型时启用beforeBodyWrite
        return !returnType.hasMethodAnnotation(IgnoreResponseWrapper.class)
                && !returnType.getParameterType().isAssignableFrom(ApiResp.class);
    }

    @Override
    public @Nullable Object beforeBodyWrite(@Nullable Object body,
                                            MethodParameter returnType,
                                            MediaType selectedContentType,
                                            Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                            ServerHttpRequest request, ServerHttpResponse response) {

        if (returnType.getParameterType().isAssignableFrom(Void.class)) {
            return ApiResp.success();
        }

        if (body == null) {
            return ApiResp.success();
        }
        if (body.getClass().isAssignableFrom(ApiResp.class)) {
            return body;
        }
        //String 特殊处理
        if (body.getClass().isAssignableFrom(String.class)) {
            response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        }

        return ApiResp.success(body);
    }
}
