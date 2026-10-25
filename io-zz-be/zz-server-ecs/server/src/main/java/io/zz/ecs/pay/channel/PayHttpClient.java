package io.zz.ecs.pay.channel;

import io.zz.support.common.exception.ResultCode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * 渠道 HTTP 调用器：JDK HttpClient 的薄封装，只做三件事——发请求、回传原始报文、把
 * path / request / response 交给 {@link PayChannelProcessor.LogWriter} 留痕。
 * <p>
 * 不抛出渠道业务异常：非 2xx 也原样返回 body，由各渠道适配器按自己的错误结构解析，
 * 避免把「渠道明确拒绝」误判为「网络故障」。网络层失败才抛 {@link ResultCode#NETWORK_FAILURE}。
 */
public final class PayHttpClient {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    private PayHttpClient() {
    }

    /**
     * JSON 请求（微信 v3、支付宝 openapi 均支持 application/json）。
     */
    public static Response postJson(String url, String path, Map<String, String> headers, String body,
                                    PayChannelProcessor.LogWriter logWriter) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        headers.forEach(builder::header);
        return execute(builder.build(), path, body, logWriter);
    }

    /**
     * 表单请求（支付宝网关以 application/x-www-form-urlencoded 提交）。
     */
    public static Response postForm(String url, String path, Map<String, String> headers, String body,
                                    PayChannelProcessor.LogWriter logWriter) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        headers.forEach(builder::header);
        return execute(builder.build(), path, body, logWriter);
    }

    /**
     * GET 请求（微信查单等）。
     */
    public static Response get(String url, String path, Map<String, String> headers,
                               PayChannelProcessor.LogWriter logWriter) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/json")
                .GET();
        headers.forEach(builder::header);
        return execute(builder.build(), path, "", logWriter);
    }

    private static Response execute(HttpRequest request, String path, String requestBody,
                                    PayChannelProcessor.LogWriter logWriter) {
        logWriter.path(path);
        logWriter.method(request.method());
        logWriter.request(requestBody);
        try {
            HttpResponse<String> response = CLIENT.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            logWriter.response(response.body());
            return new Response(response.statusCode(), response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logWriter.response("");
            throw ResultCode.NETWORK_FAILURE.toException("渠道请求被中断");
        } catch (Exception e) {
            logWriter.response("");
            throw ResultCode.NETWORK_FAILURE.toException("渠道请求失败: %s", e.getMessage());
        }
    }

    /**
     * 渠道原始响应：状态码 + 报文。
     */
    public record Response(int status, String body) {

        public boolean isOk() {
            return status >= 200 && status < 300;
        }
    }
}
