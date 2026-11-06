package io.zz.ecs.tms.provider.impl.sf;

import io.zz.support.common.exception.ResultCode;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 顺丰网关 HTTP 调用器：只负责发表单请求并回传原始报文，业务成败由适配器解析。
 * 网络层失败才抛 {@link ResultCode#NETWORK_FAILURE}；非 2xx 也原样返回，由适配器按平台错误码判断。
 */
@Component
public class SfHttpClient {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public Response postForm(String url, String form) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
                .build();
        try {
            HttpResponse<String> response = client.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Response(response.statusCode(), response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ResultCode.NETWORK_FAILURE.toException("顺丰网关请求被中断");
        } catch (Exception e) {
            throw ResultCode.NETWORK_FAILURE.toException("顺丰网关请求失败: {}", e.getMessage());
        }
    }

    public record Response(int status, String body) {

        public boolean isOk() {
            return status >= 200 && status < 300;
        }
    }
}
