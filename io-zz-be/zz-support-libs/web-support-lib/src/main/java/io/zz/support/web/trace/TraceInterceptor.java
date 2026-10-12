package io.zz.support.web.trace;

import com.google.common.base.Strings;
import io.zz.support.common.utils.TraceUtils;
import io.zz.support.common.web.ZzHeaders;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;


/**
 * 在request上下文中添加 traceId
 */
public class TraceInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String upstreamTraceId = request.getHeader(ZzHeaders.TRACE_ID.getHeader());
        if (!Strings.isNullOrEmpty(upstreamTraceId)) {
            // 优先使用上游的 traceId
            TraceUtils.putTraceId(upstreamTraceId);
        }

        String traceId = TraceUtils.getOrCreateTraceId();
        request.setAttribute(ZzHeaders.TRACE_ID.getHeader(), traceId);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        TraceUtils.removeTraceId();
    }
}

