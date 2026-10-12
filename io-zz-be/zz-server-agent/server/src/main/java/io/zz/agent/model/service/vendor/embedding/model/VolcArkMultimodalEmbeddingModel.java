package io.zz.agent.model.service.vendor.embedding.model;

import io.zz.agent.model.service.vendor.embedding.VolcArkMultimodalEmbeddingModelBuilder;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingOptions;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.embedding.EmbeddingResponseMetadata;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 火山方舟（Ark）多模态向量模型适配器：{@code POST {baseUrl}/embeddings/multimodal}。
 * <p>
 * 由 {@link VolcArkMultimodalEmbeddingModelBuilder} 按 {@code ModelVendor.ProtocolType#VOLC_ARK} 构建，
 * 存放于 {@code model.service.vendor.embedding}（厂商专属向量实现的归集包）。
 * <p>
 * 与 OpenAI 兼容向量接口的差异（因此不能直接用 spring-ai 的 {@code OpenAiEmbeddingModel}）：
 * <ul>
 *     <li>端点固定为 {@code /embeddings/multimodal}；</li>
 *     <li>{@code input} 必须是带 {@code type} 的对象数组（{@code [{"type":"text","text":"..."}]}），
 *         不接受 {@code {"input": ["..."]}} 这种纯文本数组；</li>
 *     <li>接口支持 image_url / video_url 混合输入，本适配器当前只投喂文本切片。</li>
 * </ul>
 * 响应与 OpenAI 同构：{@code {"data":[{"embedding":[...],"index":0}],"usage":{...}}}，
 * 因此仍可直接交给 Spring AI 的 {@code VectorStore} 使用。
 */
@Slf4j
public class VolcArkMultimodalEmbeddingModel implements EmbeddingModel {

    /** input 元素类型：文本 */
    private static final String INPUT_TYPE_TEXT = "text";

    /**
     * 多模态端点的 instructions 决定向量语义（生成检索向量时用），本项目只投喂文本切片，
     * 因此固定为文本检索语义。
     */
    private static final String INSTRUCTIONS =
            "Target_modality: text.\nInstruction:Represent the text for semantic retrieval.\nQuery:";

    /** 未配置 dimensions 时，用于探测模型实际输出维度的文本 */
    private static final String DIMENSION_PROBE_TEXT = "dimension";

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(60);
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .build();

    /** 多模态向量端点完整地址（baseUrl + 向量路径） */
    private final String endpointUrl;

    private final String apiKey;

    /** 模型编码，如 doubao-embedding-vision-251215 */
    private final String modelCode;

    /** 可选：输出向量维度；不传由模型默认值决定 */
    private final Integer dimensions;

    /** 输出维度缓存：未配置 dimensions 时由首次调用结果回填，避免每次都要探测 */
    private volatile int outputDimensions = -1;

    public VolcArkMultimodalEmbeddingModel(String endpointUrl, String apiKey, String modelCode, Integer dimensions) {
        Zssert.checkStringNotEmpty(endpointUrl, "火山多模态向量端点不能为空");
        Zssert.checkStringNotEmpty(apiKey, "火山多模态向量 API Key 不能为空");
        Zssert.checkStringNotEmpty(modelCode, "火山多模态向量模型编码不能为空");
        this.endpointUrl = endpointUrl;
        this.apiKey = apiKey;
        this.modelCode = modelCode;
        this.dimensions = dimensions;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<String> texts = request.getInstructions();
        Zssert.isTrue(texts != null && !texts.isEmpty(), "向量化输入不能为空");

        // Spring AI 的 EmbeddingModel.embed(List<Document>, …) 默认实现会按
        // response.getResults().get(i) 逐条取向量，要求「返回向量数 == 输入文本数」。
        // 火山多模态端点对批量 input 的返回数量不稳定（可能少于输入），这里先尝试批量，
        // 一旦数量不一致就降级为逐条向量化，保证数量严格对齐，避免上层抛 IndexOutOfBoundsException。
        List<Embedding> embeddings = parseEmbeddings(post(buildBody(texts)));
        if (embeddings.size() != texts.size()) {
            log.warn("火山多模态向量化批量返回数量({})与输入({})不一致，降级为逐条向量化",
                    embeddings.size(), texts.size());
            embeddings = embedPerText(texts);
        }
        // 回填维度缓存，避免 dimensions() 再打一次接口
        if (outputDimensions <= 0 && !embeddings.isEmpty()) {
            outputDimensions = embeddings.get(0).getOutput().length;
        }
        return new EmbeddingResponse(embeddings, metadata());
    }

    @Override
    public float[] embed(Document document) {
        Zssert.checkNonNull(document, "文档不能为空");
        EmbeddingOptions options = EmbeddingOptions.builder().model(modelCode).build();
        return call(new EmbeddingRequest(List.of(document.getText()), options)).getResult().getOutput();
    }

    /**
     * 输出维度：优先取配置值，其次取已完成调用的返回值，都没有时探测一次并缓存
     * （向量库建集合需要维度，不能每次调用都打一次接口）。
     */
    @Override
    public int dimensions() {
        if (dimensions != null) {
            return dimensions;
        }
        if (outputDimensions <= 0) {
            outputDimensions = embed(Document.builder().text(DIMENSION_PROBE_TEXT).build()).length;
        }
        return outputDimensions;
    }

    /**
     * POST JSON；非 2xx 直接把上游响应体带出来，便于定位 badRequest 的具体原因。
     */
    private String post(Map<String, Object> body) {
        HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(endpointUrl))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(JsonUtil.toJsonString(body)))
                .build();
        try {
            HttpResponse<String> response = HTTP_CLIENT.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            Zssert.check(response.statusCode() >= 200 && response.statusCode() < 300,
                    ResultCode.NETWORK_FAILURE, "火山多模态向量化接口返回错误[{}]：{}", response.statusCode(), response.body());
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ResultCode.NETWORK_FAILURE.toException("调用火山多模态向量化接口被中断");
        } catch (IOException e) {
            throw ResultCode.NETWORK_FAILURE.toException("调用火山多模态向量化接口异常: {}", e.getMessage(), e);
        }
    }

    /**
     * 构造请求体：多模态端点要求 input 为带 type 的对象数组。
     */
    private Map<String, Object> buildBody(List<String> texts) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", modelCode);
        body.put("instructions", INSTRUCTIONS);
        body.put("encoding_format", "float");
        if (dimensions != null) {
            body.put("dimensions", dimensions);
        }
        body.put("input", texts.stream()
                .map(text -> Map.of("type", INPUT_TYPE_TEXT, "text", text))
                .toList());
        return body;
    }

    /**
     * 逐条向量化：每条文本单独发起一次请求，保证「返回向量数 == 输入文本数」。
     * 仅当批量调用返回数量与输入不一致时作为降级路径使用。
     */
    private List<Embedding> embedPerText(List<String> texts) {
        List<Embedding> embeddings = new ArrayList<>(texts.size());
        for (String text : texts) {
            List<Embedding> single = parseEmbeddings(post(buildBody(List.of(text))));
            Zssert.isTrue(single.size() == 1, ResultCode.NETWORK_FAILURE,
                    "火山多模态向量化单条返回异常，期望 1 条实际 " + single.size());
            embeddings.add(single.get(0));
        }
        return embeddings;
    }

    /**
     * 解析 {@code {"data":[{"embedding":[...],"index":0}]}}；data 为单对象时同样兼容。
     * 按响应中的 index 字段重排，保证返回顺序与输入顺序一致。
     */
    private List<Embedding> parseEmbeddings(String response) {
        JsonNode root = JsonUtil.readTree(response);
        JsonNode data = root == null ? null : root.get("data");
        Zssert.checkNonNull(data, ResultCode.NETWORK_FAILURE, "火山多模态向量化接口响应缺少 data：{}", response);

        Map<Integer, Embedding> byIndex = new TreeMap<>();
        for (JsonNode node : data.isArray() ? data : List.of(data)) {
            JsonNode vector = node.get("embedding");
            Zssert.checkNonNull(vector, ResultCode.NETWORK_FAILURE, "火山多模态向量化接口响应缺少 embedding：{}", response);
            float[] output = new float[vector.size()];
            for (int i = 0; i < vector.size(); i++) {
                output[i] = (float) vector.get(i).asDouble();
            }
            int idx = node.has("index") ? node.get("index").asInt() : byIndex.size();
            byIndex.put(idx, new Embedding(output, idx));
        }
        return new ArrayList<>(byIndex.values());
    }

    private EmbeddingResponseMetadata metadata() {
        EmbeddingResponseMetadata metadata = new EmbeddingResponseMetadata();
        metadata.setModel(modelCode);
        return metadata;
    }
}
