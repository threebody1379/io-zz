package io.zz.agent.model.service.vendor.embedding;

import io.zz.agent.model.service.vendor.EmbeddingModelBuilder;
import io.zz.agent.model.service.vendor.ModelMeta;
import io.zz.agent.model.service.vendor.embedding.model.VolcArkMultimodalEmbeddingModel;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

/**
 * 火山方舟多模态向量模型构建器：端点与请求体都与 OpenAI 不同，产出
 * {@link VolcArkMultimodalEmbeddingModel}（{@code POST {baseUrl}/embeddings/multimodal}）。
 */
@Component
public class VolcArkMultimodalEmbeddingModelBuilder implements EmbeddingModelBuilder {

    @Override
    public EmbeddingModel buildEmbeddingModel(ModelMeta meta, Integer dimensions) {
        return new VolcArkMultimodalEmbeddingModel(
                endpointUrl(meta.getBaseUrl(), meta.getEmbeddingPath()),
                meta.getApiKey(),
                meta.getModelCode(),
                dimensions);
    }

    /** 拼完整端点地址：baseUrl 末尾斜杠与路径已由 ModelSelector 归一，这里只做拼接 */
    private static String endpointUrl(String baseUrl, String path) {
        return StringUtils.stripEnd(StringUtils.trimToEmpty(baseUrl), "/") + StringUtils.defaultString(path);
    }
}
