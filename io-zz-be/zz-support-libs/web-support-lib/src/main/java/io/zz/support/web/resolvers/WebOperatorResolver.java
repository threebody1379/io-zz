package io.zz.support.web.resolvers;

import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.context.ZzContext;
import io.zz.support.common.web.context.ZzAccount;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

public class WebOperatorResolver implements HandlerMethodArgumentResolver {
    @Override
    public boolean supportsParameter(MethodParameter methodParameter) {
        return WebOperator.class.isAssignableFrom(methodParameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter,
                                  ModelAndViewContainer mavContainer,
                                  NativeWebRequest webRequest,
                                  WebDataBinderFactory binderFactory) throws Exception {

        ZzAccount account = ZzContext.getAccount();
        if (account != null) {
            return account.toOperator();
        }
        return WebOperator.EMPTY;
    }
}
