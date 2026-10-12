package io.zz.support.common.utils;

import com.google.common.base.Strings;
import io.zz.support.common.web.ZzHeaders;
import lombok.experimental.UtilityClass;
import org.slf4j.MDC;

import static io.zz.support.common.web.ZzHeaders.TRACE_ID;

@UtilityClass
public class TraceUtils {

    public String getOrCreateTraceId() {
        String res = MDC.get(TRACE_ID.getHeader());
        if (Strings.isNullOrEmpty(res)) {
            res = UUIDBuilder.generateShortUuid();
            MDC.put(TRACE_ID.getHeader(), res);
        }
        return res;
    }

    public String getTraceId() {
        return MDC.get(TRACE_ID.getHeader());
    }

    public void putTraceId(String traceId) {
        MDC.put(ZzHeaders.TRACE_ID.getHeader(), traceId);
    }

    public void removeTraceId() {
        MDC.remove(ZzHeaders.TRACE_ID.getHeader());
    }
}
