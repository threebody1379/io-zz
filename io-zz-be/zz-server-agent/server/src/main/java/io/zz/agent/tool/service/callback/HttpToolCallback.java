package io.zz.agent.tool.service.callback;

import io.zz.agent.tool.entity.Tool;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * HTTP 类型工具的运行期执行器：把一次外部 HTTP 调用封装成 {@link ToolCallback}。
 * 底层使用 JDK 自带的 {@link HttpClient}，不依赖 Spring RestClient。
 * <p>
 * 工具名 / inputSchema 的规整复用 {@link AbstractToolCallback} 基类，本类只关注 HTTP 执行与配置解析。
 * <p>
 * 配置（{@link Tool#getConfig()}）约定：
 * <ul>
 *   <li>{@code url}    ：必填，请求地址</li>
 *   <li>{@code method} ：选填，默认 POST（GET/POST/PUT/DELETE/PATCH）</li>
 *   <li>{@code headers}：选填，固定请求头（Map）</li>
 * </ul>
 * 模型按 inputSchema 传入的入参：POST/PUT/PATCH 整体作为 JSON body；GET/DELETE 整体作为 query 参数。
 * <p>
 * 扩展点（后续按需补齐，均落在 config 或本类内）：
 * <ol>
 *   <li>鉴权：从 config 读 auth（Bearer / Basic / API-Key）注入请求头；</li>
 *   <li>入参映射：支持把入参映射到 url path / query / header / body 字段级绑定，而非整体透传；</li>
 *   <li>出参解析：按 outputSchema 校验/裁剪响应体（目前直接返回原始字符串）；</li>
 *   <li>超时 / 重试 / 熔断：调整 connectTimeout/timeout，或包一层重试逻辑；</li>
 *   <li>同步/异步：需要并发时改用 {@link HttpClient#sendAsync}；</li>
 *   <li>静态 body 模板：config.body 作为模板，与入参做占位符合并。</li>
 * </ol>
 */
public class HttpToolCallback extends AbstractToolCallback {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);

    private final String url;
    private final String method;
    private final Map<String, String> headers;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .build();

    public HttpToolCallback(Tool tool) {
        // 工具定义（name / inputSchema 规整）统一交给基类处理
        super(tool.getName(), tool.getDescription(), tool.getInputSchema());

        Map<String, Object> config = tool.getConfig() == null ? Map.of() : tool.getConfig();
        String rawUrl = (String) config.get("url");
        Zssert.checkStringNotEmpty(rawUrl, ResultCode.INVALID_PARAMS, "HTTP工具[%s]缺少url配置", tool.getName());
        this.url = rawUrl;
        this.method = ((String) config.getOrDefault("method", "POST")).toUpperCase(Locale.ROOT);
        @SuppressWarnings("unchecked")
        Map<String, Object> rawHeaders = (Map<String, Object>) config.getOrDefault("headers", Map.of());
        this.headers = rawHeaders.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue() == null ? "" : e.getValue().toString()));
    }

    @Override
    public String call(String toolInput) {
        Map<String, Object> input = parseInput(toolInput);
        boolean bodyMethod = !(method.equals("GET") || method.equals("DELETE")
                || method.equals("HEAD") || method.equals("OPTIONS"));
        URI uri = (method.equals("GET") || method.equals("DELETE")) ? buildUri(url, input) : URI.create(url);
        HttpRequest.BodyPublisher body = bodyMethod
                ? HttpRequest.BodyPublishers.ofString(JsonUtil.toJsonString(input == null ? Map.of() : input), StandardCharsets.UTF_8)
                : HttpRequest.BodyPublishers.noBody();

        HttpRequest.Builder reqB = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(REQUEST_TIMEOUT);
        headers.forEach(reqB::header);
        HttpRequest request = reqB.method(method, body).build();

        try {
            HttpResponse<String> resp = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return resp.body();
        } catch (Exception e) {
            throw new RuntimeException("HTTP工具[" + getToolDefinition().name() + "]调用失败", e);
        }
    }

    /**
     * 对 GET/DELETE，把入参整体拼成 query string（key/value 做 URL 编码）。
     */
    private static URI buildUri(String url, Map<String, Object> input) {
        if (input == null || input.isEmpty()) {
            return URI.create(url);
        }
        StringBuilder sb = new StringBuilder(url);
        sb.append(url.contains("?") ? '&' : '?');
        boolean first = true;
        for (Map.Entry<String, Object> e : input.entrySet()) {
            if (!first) {
                sb.append('&');
            }
            sb.append(encode(e.getKey())).append('=').append(encode(String.valueOf(e.getValue())));
            first = false;
        }
        return URI.create(sb.toString());
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseInput(String toolInput) {
        if (toolInput == null || toolInput.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed = JsonUtil.toObject(toolInput, Map.class);
            return parsed == null ? Map.of() : parsed;
        } catch (Exception e) {
            return Map.of();
        }
    }
}
