package io.zz.sns.external.adapter.wechat;

import io.zz.support.common.exception.ResultCode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 微信开放接口 HTTP 调用器：JDK HttpClient 薄封装，只做发请求与回传原始报文。
 * <p>
 * 非 2xx 也原样返回 body，由微信适配器按 errcode / errmsg 解析，避免把「微信明确拒绝」
 * 误判为网络故障；只有网络层失败才抛 {@link ResultCode#NETWORK_FAILURE}。
 */
public final class WechatHttpClient {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    private WechatHttpClient() {
    }

    public static Response get(String url) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/json")
                .GET()
                .build();
        return execute(request);
    }

    public static Response postJson(String url, String body) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return execute(request);
    }

    private static Response execute(HttpRequest request) {
        try {
            HttpResponse<String> response = CLIENT.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Response(response.statusCode(), response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ResultCode.NETWORK_FAILURE.toException("微信请求被中断");
        } catch (Exception e) {
            throw ResultCode.NETWORK_FAILURE.toException("微信请求失败: %s", e.getMessage());
        }
    }

    /** 微信原始响应：状态码 + 报文 */
    public record Response(int status, String body) {
        public boolean isOk() {
            return status >= 200 && status < 300;
        }
    }
}
