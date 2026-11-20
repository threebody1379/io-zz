package io.zz.support.web.context;

import com.google.common.base.Strings;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TokenUtils;
import io.zz.support.common.web.ZzHeaders;
import io.zz.support.common.web.context.ZzContext;
import io.zz.support.common.web.context.ZzAccount;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;

import javax.crypto.SecretKey;
import java.lang.annotation.Annotation;

/**
 * 用户上下文拦截器：
 * 1. preHandle 阶段解析当前用户（JWT / 网关下发的 Zz-User Header）放入 ZzContext，
 * 保证 Controller 执行期间可获取到用户；
 * 2. afterCompletion 清理 ThreadLocal，避免线程复用导致用户串号。
 */
@Slf4j
public class ZzContextInterceptor implements HandlerInterceptor {

    private final SecretKey secretKey;
    private final HeaderSourceMode headerSourceMode;

    @Builder
    public ZzContextInterceptor(@Nullable SecretKey secretKey, HeaderSourceMode headerSourceMode) {
        if (headerSourceMode == HeaderSourceMode.JWT) {
            Zssert.checkNonNull(secretKey, "secretKey不能为空");
        }
        this.secretKey = secretKey;
        this.headerSourceMode = headerSourceMode;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        if (handler.getClass().isAssignableFrom(ResourceHttpRequestHandler.class)) {
            return true;
        }
        IgnoreAuth ignoreAuth = getAnnotation((HandlerMethod) handler, IgnoreAuth.class);

        String servername = request.getHeader(ZzHeaders.ZZ_SERVER_HEADER.getHeader());
        ZzAccount zzUser = from(request);
        if (zzUser == null) {
            if (ignoreAuth == null) {
                throw ResultCode.TOKEN_EXPIRED.toException();
            }
            ZzContext.init(servername, null);
            return true;
        }

        Zssert.check(zzUser.getTokenType() == ZzAccount.TokenType.ACCESS, ResultCode.TOKEN_INVALID);
        ZzContext.init(servername, zzUser);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                @Nullable Exception ex) {
        ZzContext.clear();
    }

    private ZzAccount from(HttpServletRequest request) {
        if (headerSourceMode == HeaderSourceMode.HEADER) {
            return fromHeader(request);
        }
        if (headerSourceMode == HeaderSourceMode.JWT) {
            return ZzAccount.ofJwtAuthorization(request.getHeader("Authorization"), secretKey);
        }
        if (headerSourceMode == HeaderSourceMode.ALL) {
            ZzAccount zzUser = fromHeader(request);
            if (zzUser != null) {
                return zzUser;
            }
            if (secretKey != null) {
                return ZzAccount.ofJwtAuthorization(request.getHeader("Authorization"), secretKey);
            }
        }
        return null;
    }

    private ZzAccount fromHeader(HttpServletRequest request) {
        String userJson = request.getHeader(ZzHeaders.ZZ_USER_HEADER.getHeader());
        if (Strings.isNullOrEmpty(userJson)) {
            return null;
        }
        return ZzHeaders.ZZ_USER_HEADER.decode(userJson);
    }

    private <T extends Annotation> T getAnnotation(HandlerMethod handlerMethod, Class<T> clazz) {
        T annotation = handlerMethod.getMethodAnnotation(clazz);
        if (annotation != null) {
            return annotation;
        }
        annotation = AnnotationUtils.findAnnotation(handlerMethod.getBeanType(), clazz);
        return annotation;
    }

    public enum HeaderSourceMode {
        JWT,
        HEADER,
        ALL;
    }
}
