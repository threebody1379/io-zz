package io.zz.agent.model.service.vendor;

import io.zz.agent.model.service.vendor.embedding.OpenAiEmbeddingModelBuilder;
import org.springframework.ai.embedding.EmbeddingModel;

/**
 * 向量模型构建器：把「凭证 + 厂商 + 模型」配置构造成 Spring AI 的 {@link EmbeddingModel}。
 * <p>
 * 每个协议一种实现（如 {@link OpenAiEmbeddingModelBuilder}、火山多模态的
 * {@code VolcArkMultimodalEmbeddingModelBuilder}），实现类在 {@code ModelVendor.ProtocolType}
 * 上登记，由 {@code ModelSelectorImpl} 按协议从容器取实例调用；必须注册成 Spring Bean（{@code @Component}）。
 */
public interface EmbeddingModelBuilder {

    /**
     * 构建向量模型客户端。
     *
     * @param meta       凭证/厂商/模型合并配置（端点路径已解析完）
     * @param dimensions 期望输出维度（降维用）；为 null 时由模型默认维度决定
     * @return Spring AI 向量模型
     */
    EmbeddingModel buildEmbeddingModel(ModelMeta meta, Integer dimensions);
}
