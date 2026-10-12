package io.zz.agent.model.service.vendor.embedding;

import io.zz.agent.model.service.vendor.EmbeddingModelBuilder;
import io.zz.agent.model.service.vendor.ModelMeta;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.stereotype.Component;

/**
 * OpenAI 兼容协议的向量模型构建器：{@code POST {baseUrl}{embeddingPath}}，
 * 请求体为 {@code {"input": ["文本"], "model": "..."}}。百炼兼容模式同样走本实现。
 */
@Component
public class OpenAiEmbeddingModelBuilder implements EmbeddingModelBuilder {

    @Override
    public OpenAiEmbeddingModel buildEmbeddingModel(ModelMeta meta, Integer dimensions) {
        // spring-ai 2.0.0-M2 起 baseUrl/apiKey 归属 OpenAiApi，不在 OpenAiEmbeddingOptions 上
        OpenAiApi openAiApi = OpenAiApi.builder()
                .baseUrl(meta.getBaseUrl())
                .apiKey(meta.getApiKey())
                // 路径已在 ModelMeta 里解析完（厂商配置 → 协议默认 → 版本段对齐）
                .embeddingsPath(meta.getEmbeddingPath())
                .build();
        OpenAiEmbeddingOptions.Builder optionsBuilder = OpenAiEmbeddingOptions.builder()
                .model(meta.getModelCode());
        // 降维：仅当显式指定维度时设置（text-embedding-3 及以后支持；为 null 用模型默认维度）
        if (dimensions != null) {
            optionsBuilder.dimensions(dimensions);
        }
        // spring-ai 2.0.0-M2 的 OpenAiEmbeddingModel 尚未提供 builder()，使用构造函数
        return new OpenAiEmbeddingModel(openAiApi, MetadataMode.EMBED, optionsBuilder.build());
    }
}
