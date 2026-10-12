package io.zz.support.web.resolvers;

import io.zz.support.common.web.context.ZzClient;
import io.zz.support.web.utils.ClientIpUtils;
import io.zz.support.web.utils.UserAgentUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

public class ZzClientResolver implements HandlerMethodArgumentResolver {
    @Override
    public boolean supportsParameter(MethodParameter methodParameter) {
        return ZzClient.class.isAssignableFrom(methodParameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter,
                                  ModelAndViewContainer mavContainer,
                                  NativeWebRequest webRequest,
                                  WebDataBinderFactory binderFactory) throws Exception {
        // 获取 ip os
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
        return ZzClient.builder()
                .ip(ClientIpUtils.getClientIp(request))
                .os(UserAgentUtils.parseOs(request == null ? null : request.getHeader("User-Agent")))
                .build();
    }
}
