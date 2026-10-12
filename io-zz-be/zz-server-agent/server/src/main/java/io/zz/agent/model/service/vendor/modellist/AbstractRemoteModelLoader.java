package io.zz.agent.model.service.vendor.modellist;

import com.google.common.collect.Iterables;
import io.zz.agent.model.service.ModelCredentialService.RemoteModel;
import io.zz.agent.model.service.vendor.RemoteModelLoader;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 模型列表加载器的公共实现：发 GET 请求 + 解析 {@code {"data":[{"id":"...","display_name":"..."}]}}。
 * <p>
 * 各协议只差「鉴权头」与「名称字段」，子类实现 {@link #headers(String)} / {@link #nameField()} 即可。
 */
public abstract class AbstractRemoteModelLoader implements RemoteModelLoader {

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(30);

    @Override
    public List<RemoteModel> load(RemoteModelMeta meta) {
        return parseModels(httpGet(joinUrl(meta.getBaseUrl(), meta.getModelsPath()), headers(meta.getApiKey())), nameField());
    }

    /** 鉴权请求头 */
    protected abstract Map<String, String> headers(String apiKey);

    /** 名称字段；返回 null 表示直接用 id 作为名称 */
    protected String nameField() {
        return null;
    }

    /**
     * 拼接 baseUrl 与端点路径：baseUrl 末段已是版本段时，去掉路径里重复写的那一段
     * （{@code .../v1} + {@code /v1/models} → {@code .../v1/models}），否则会被上游 404。
     */
    private static String joinUrl(String baseUrl, String path) {
        String base = StringUtils.stripEnd(StringUtils.trimToEmpty(baseUrl), "/");
        String suffix = StringUtils.defaultString(path);
        String versionSegment = versionSegment(base);
        return base + (suffix.startsWith(versionSegment + "/")
                ? StringUtils.substring(suffix, versionSegment.length())
                : suffix);
    }

    /**
     * 取 baseUrl 末段的版本段：{@code https://x/compatible-mode/v1} → {@code /v1}；
     * 裸域名或末段不是 {@code vN} 时返回空串。
     */
    private static String versionSegment(String baseUrl) {
        String lastSegment = Iterables.getLast(UriComponentsBuilder
                .fromUriString(StringUtils.trimToEmpty(baseUrl))
                .build()
                .getPathSegments(), "");
        return lastSegment.matches("v\\d+") ? "/" + lastSegment : "";
    }

    private String httpGet(String url, Map<String, String> headers) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(HTTP_TIMEOUT)
                .GET();
        headers.forEach(builder::header);
        try {
            HttpResponse<String> response = HTTP_CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            Zssert.check(response.statusCode() >= 200 && response.statusCode() < 300,
                    ResultCode.RUNTIME_EXCEPTION, "调用厂商模型列表接口失败[{}]：{}",
                    response.statusCode(), response.body());
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ResultCode.RUNTIME_EXCEPTION.toException("调用厂商模型列表接口被中断");
        } catch (IOException e) {
            throw ResultCode.RUNTIME_EXCEPTION.toException("调用厂商模型列表接口异常：{}", e.getMessage());
        }
    }

    /**
     * 解析厂商返回：{@code {"data":[{"id":"xxx","display_name":"xxx"}]}}。
     *
     * @param nameField 名称字段，为空表示用 id 作为名称
     */
    private List<RemoteModel> parseModels(String body, String nameField) {
        JsonNode root = JsonUtil.readTree(body);
        JsonNode data = root == null ? null : root.get("data");
        if (data == null || !data.isArray()) {
            return List.of();
        }
        List<RemoteModel> models = new ArrayList<>();
        for (JsonNode node : data) {
            String code = text(node.get("id"));
            if (StringUtils.isBlank(code)) {
                continue;
            }
            String name = nameField == null ? code : StringUtils.defaultIfBlank(text(node.get(nameField)), code);
            models.add(RemoteModel.builder().code(code).name(name).build());
        }
        return models;
    }

    private static String text(JsonNode node) {
        return node == null || node.isNull() ? null : node.asString();
    }
}
