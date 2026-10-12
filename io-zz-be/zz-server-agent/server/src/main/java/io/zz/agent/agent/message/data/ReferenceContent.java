package io.zz.agent.agent.message.data;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 知识库引用消息体：{@link io.zz.agent.agent.message.AgentMessage.Type#rag_reference}
 * 片段的内容载体，承载本轮回答命中的全部 {@link ReferenceContent.RagReference}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReferenceContent implements IMessageContent {

    private List<RagReference> references;

    /**
     * 一轮回答命中的知识库引用：记录「用了哪个知识库」以及「命中了其中哪些文档」，
     * 通过 {@link io.zz.agent.agent.message.AgentMessage} 的 {@code rag_reference} 消息体
     * 下发给前端并旁路落库。
     * <p>
     * 文档 id 取自向量 metadata 的 {@code documentId}（与写入向量时的
     * {@link io.zz.agent.rag.service.KnowledgeRetrieveService#DOCUMENT_ID_KEY} 对齐），
     * 对应 {@link io.zz.agent.rag.entity.KnowledgeDocument#getId()}，前端可据此跳转文档详情。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RagReference {

        /**
         * 知识库 id（{@link io.zz.agent.rag.entity.Knowledge#getId()}）
         */
        private Long knowledgeId;

        /**
         * 知识库名称，用于前端直接展示
         */
        private String knowledgeName;

        /**
         * 本次命中的文档（按最佳命中得分降序）
         */
        private List<DocumentRef> documents;

        /**
         * 单个命中文档。
         */
        @Data
        @Builder
        @NoArgsConstructor
        @AllArgsConstructor
        public static class DocumentRef {

            /**
             * 文档 id（ knowledge_document.id，来自切片 metadata 的 documentId）
             */
            private String documentId;

            /**
             * 文档标题，元数据缺失时为 null
             */
            private String title;

            /**
             * 命中该文档的切片所属 Collection id
             */
            private Long collectionId;

            /**
             * 命中该文档的切片所属 Collection 名称
             */
            private String collectionName;

            /**
             * 该文档的最佳（最高）命中得分
             */
            private Double score;

            /**
             * 该文档命中的切片条数
             */
            private Integer hitCount;
        }
    }
}
