package io.zz.agent.rag.datasource;

import io.zz.agent.rag.entity.KnowledgeCollection;
import io.zz.agent.rag.entity.KnowledgeDataSource;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.List;

/**
 * 向量数据源连接器：封装某个向量库实例（Qdrant 等）的连接与集合管理能力。
 * <p>
 * 以原型（prototype）Bean 形式存在：每次 {@link DataSourceService#getProvider(String)} 按 code 取到一个新实例，
 * 先调用 {@link #init(KnowledgeDataSource)} 绑定配置，之后即可使用集合管理与检索能力。
 * 新增向量库类型时，只需实现本接口，并在 {@link KnowledgeDataSource.Type} 中登记 {@code clazz}，
 * 无需改动 {@link DataSourceService} 的派发逻辑。
 */
public interface DataSourceProvider {

    /**
     * 绑定数据源配置，并 lazy 建立底层客户端连接。
     *
     * @param knowledgeDataSource 向量数据源配置（含 url / 鉴权 / type）
     */
    void init(KnowledgeDataSource knowledgeDataSource);

    /**
     * 数据源编码，等价于 {@link KnowledgeDataSource#getCode()}；未 init 时返回 null。
     */
    String getCode();

    /**
     * 列出该实例下的所有 collection 名称。
     */
    List<String> listCollections();

    /**
     * 查询单个 collection 的元信息（状态、点数、向量维度/距离等）。
     *
     * @return 固定结构的 {@link CollectionDetail} 快照
     */
    CollectionDetail getCollectionDetail(String collectionName);

    /**
     * 新建 collection。
     *
     * @param param 建库参数（名称 / 维度 / 距离度量方式）
     */
    void createCollection(CreateCollectionParam param);

    /**
     * 构造指向指定 collection 的 {@link VectorStore}，用于文档的增删改与向量检索。
     *
     * @param embeddingModel 嵌入模型，须与 collection 的 dimension 匹配
     * @param collectionName 目标 collection 名称
     */
    VectorStore getVectorStore(EmbeddingModel embeddingModel, String collectionName);

    /**
     * 释放底层连接（关闭客户端、释放 gRPC channel 等）。
     * 由 {@link DataSourceService} 在缓存剔除或应用关闭时统一调用；
     * 默认空实现，无需释放资源的实现可忽略。注意：原型 Bean 不会被 Spring 自动销毁，
     * 必须靠调用方显式关闭，否则 gRPC 连接/线程会泄漏。
     */
    default void close() {
    }

    /**
     * 新建 collection 的参数封装。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class CreateCollectionParam {

        /**
         * collection 名称，取 {@code KnowledgeCollection} 的 name
         */
        private String collectionName;

        /**
         * 向量维度，须与嵌入模型输出维度一致（如 1024）
         */
        private int dimension;

        /**
         * 距离度量方式，与向量库一致
         */
        private KnowledgeCollection.Distance distance;
    }
}
