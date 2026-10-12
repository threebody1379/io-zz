package io.zz.agent.model.service;


import io.zz.agent.model.entity.Model;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;

import java.util.Optional;

public interface ModelSelector {

    /**
     * 根据凭证+ 模型得到一个合适的模型
     */
    Optional<ChatModel> getModelByCode(GetModelReq req);

    /**
     * 根据凭证 + 模型得到一个向量（Embedding）模型。
     * 当请求未指定 {@link GetModelReq#modelType} 时，默认按 {@link Model.Type#EMBEDDING} 过滤。
     */
    Optional<EmbeddingModel> getEmbeddingModelByCode(GetModelReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class GetModelReq{
        String credentialCode;
        String modelCode;
        Model.Type modelType;
        /** 期望输出维度（降维用）；为 null 时由模型默认维度决定 */
        Integer dimensions;
    }
}
