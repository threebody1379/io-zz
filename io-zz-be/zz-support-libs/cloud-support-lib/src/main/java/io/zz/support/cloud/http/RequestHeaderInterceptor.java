package io.zz.support.cloud.http;

import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.utils.TraceUtils;
import io.zz.support.common.web.ZzHeaders;
import io.zz.support.common.web.context.ZzContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

public class RequestHeaderInterceptor implements ClientHttpRequestInterceptor {

    private final AppRuntime appRuntime;

    public RequestHeaderInterceptor(AppRuntime appRuntime) {
        this.appRuntime = appRuntime;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution) throws IOException {
        HttpHeaders headers = request.getHeaders();
        // 固定自定义Header
        headers.set(ZzHeaders.TRACE_ID.getHeader(), TraceUtils.getOrCreateTraceId());
        headers.set(ZzHeaders.ZZ_SERVER_HEADER.getHeader(), appRuntime.getServername());
        ZzContext.getAccountOpt().ifPresent(p ->
                headers.set(ZzHeaders.ZZ_ACCOUNT_HEADER.getHeader(), ZzHeaders.ZZ_ACCOUNT_HEADER.encode(p)));
        DataIsolationContext.getOrgOpt().ifPresent(p -> {
            headers.set(ZzHeaders.ZZ_DATA_ISOLATION.getHeader(), ZzHeaders.ZZ_DATA_ISOLATION.encode(p));
        });
        headers.set("Content-Type", "application/json;charset=utf-8");

        return execution.execute(request, body);
    }
}