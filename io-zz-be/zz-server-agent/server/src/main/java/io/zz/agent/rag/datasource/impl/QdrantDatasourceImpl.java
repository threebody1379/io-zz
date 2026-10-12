package io.zz.agent.rag.datasource.impl;

import io.qdrant.client.QdrantClient;
import io.qdrant.client.QdrantGrpcClient;
import io.qdrant.client.grpc.Collections;
import io.zz.agent.rag.datasource.CollectionDetail;
import io.zz.agent.rag.datasource.DataSourceProvider;
import io.zz.agent.rag.datasource.DataSourceProvider.CreateCollectionParam;
import io.zz.agent.rag.entity.KnowledgeCollection.Distance;
import io.zz.agent.rag.entity.KnowledgeDataSource;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.qdrant.QdrantVectorStore;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.util.List;
import java.util.concurrent.ExecutionException;

import static org.springframework.beans.factory.config.BeanDefinition.SCOPE_PROTOTYPE;

/**
 * Qdrant 向量数据源实现。
 * <p>
 * 以原型 Bean 注入容器，由 {@link io.zz.agent.rag.datasource.DataSourceService} 按 code 取出后
 * 调用 {@link #init(KnowledgeDataSource)} 绑定连接。底层基于 Qdrant gRPC 客户端，
 * 集合的增删查走原生客户端，文档的向量读写走 Spring AI 的 {@link QdrantVectorStore}。
 */
@Slf4j
@Component
@Scope(value = SCOPE_PROTOTYPE)
public class QdrantDatasourceImpl implements DataSourceProvider {

    private KnowledgeDataSource dataSource;
    private QdrantClient qdrantClient;

    @Override
    public void init(KnowledgeDataSource knowledgeDataSource) {
        Zssert.checkNonNull(knowledgeDataSource, "向量数据源配置不能为空");
        Zssert.checkStringNotEmpty(knowledgeDataSource.getUrl(), "向量数据源地址(url)不能为空");
        this.dataSource = knowledgeDataSource;
        this.qdrantClient = buildClient(knowledgeDataSource);
    }

    @Override
    public String getCode() {
        return dataSource == null ? null : dataSource.getCode();
    }

    @Override
    public void close() {
        if (qdrantClient != null) {
            try {
                qdrantClient.close();
            } catch (Exception e) {
                log.warn("关闭 Qdrant 客户端失败: dataSource={}", getCode(), e);
            } finally {
                qdrantClient = null;
            }
        }
    }

    @Override
    public List<String> listCollections() {
        try {
            return List.copyOf(qdrantClient.listCollectionsAsync().get());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ResultCode.RUNTIME_EXCEPTION.toException("列出 Qdrant collection 被中断", e);
        } catch (ExecutionException e) {
            throw ResultCode.NETWORK_FAILURE.toException("列出 Qdrant collection 失败", e.getCause());
        }
    }

    @Override
    public CollectionDetail getCollectionDetail(String collectionName) {
        Zssert.checkStringNotEmpty(collectionName, "collection 名称不能为空");
        try {
            Collections.CollectionInfo info = qdrantClient.getCollectionInfoAsync(collectionName).get();
            CollectionDetail detail = new CollectionDetail();
            detail.setStatus(info.getStatus().name());
            detail.setPointsCount(info.getPointsCount());
            detail.setSegmentsCount(info.getSegmentsCount());
            Collections.VectorsConfig vectorsConfig = info.getConfig().getParams().getVectorsConfig();
            Collections.VectorParams vp = switch (vectorsConfig.getConfigCase()) {
                case PARAMS -> vectorsConfig.getParams();
                case PARAMS_MAP -> vectorsConfig.getParamsMap().getMapMap().values().stream().findFirst().orElse(null);
                default -> null; // CONFIG_NOT_SET
            };
            if (vp != null) {
                // 向量库 vectors.size / distance 翻译为 embeddingDim / Distance 枚举
                detail.setEmbeddingDim((int) vp.getSize());
                detail.setDistance(fromQdrant(vp.getDistance().name()));
            }
            return detail;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ResultCode.RUNTIME_EXCEPTION.toException("查询 Qdrant collection 元信息被中断", e);
        } catch (ExecutionException e) {
            throw ResultCode.NETWORK_FAILURE.toException("查询 Qdrant collection 元信息失败", e.getCause());
        }
    }

    @Override
    public void createCollection(CreateCollectionParam param) {
        String collectionName = param.getCollectionName();
        int dimension = param.getDimension();
        Distance distance = param.getDistance();
        Zssert.checkStringNotEmpty(collectionName, "collection 名称不能为空");
        Zssert.isTrue(dimension > 0, "向量维度必须大于 0");
        Zssert.checkNonNull(distance, "向量距离度量方式(distance)不能为空");
        Collections.Distance qdrantDistance = toQdrant(distance);
        Zssert.checkNonNull(qdrantDistance, ResultCode.INVALID_PARAMS,
                "不支持的向量距离度量方式(distance): " + distance.name());
        try {
            Collections.VectorParams vectorParams = Collections.VectorParams.newBuilder()
                    .setSize(dimension)
                    .setDistance(qdrantDistance)
                    .build();
            qdrantClient.createCollectionAsync(collectionName, vectorParams).get();
            log.info("Qdrant collection 创建成功: dataSource={}, collection={}, dimension={}, distance={}",
                    getCode(), collectionName, dimension, distance.name());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ResultCode.RUNTIME_EXCEPTION.toException("创建 Qdrant collection 被中断", e);
        } catch (ExecutionException e) {
            throw ResultCode.NETWORK_FAILURE.toException("创建 Qdrant collection 失败", e.getCause());
        }
    }

    @Override
    public VectorStore getVectorStore(EmbeddingModel embeddingModel, String collectionName) {
        Zssert.checkNonNull(embeddingModel, "嵌入模型不能为空");
        Zssert.checkStringNotEmpty(collectionName, "collection 名称不能为空");
        return QdrantVectorStore.builder(qdrantClient, embeddingModel)
                .collectionName(collectionName)
                .initializeSchema(true)
                .build();
    }

    /**
     * 根据 url / 鉴权信息构造 Qdrant gRPC 客户端。
     * <p>
     * url 形如 {@code http://127.0.0.1:6333} 或 {@code https://qdrant.example.com}；
     * 未显式带端口时按协议兜底（http→6333 / https→6334）。password 作为 apiKey 透传。
     */
    private QdrantClient buildClient(KnowledgeDataSource ds) {
        URI uri = URI.create(ds.getUrl());
        String host = uri.getHost();
        boolean useTls = "https".equalsIgnoreCase(uri.getScheme());
        // Qdrant 的 gRPC 端口固定为 6334（REST 为 6333，是 HTTP/1.1；gRPC 客户端连 6333 会报 http2 exception）。
        // 未显式带端口时默认走 gRPC 端口 6334；若 url 显式填了 6333（REST 端口），如实连接并暴露错误，不静默纠正。
        int port = uri.getPort() != -1 ? uri.getPort() : 6334;
        QdrantGrpcClient.Builder builder = QdrantGrpcClient.newBuilder(host, port, useTls);
        if (StringUtils.hasText(ds.getPassword())) {
            builder.withApiKey(ds.getPassword());
        }
        return new QdrantClient(builder.build());
    }

    /**
     * 由向量库返回的字符串（如 Euclid / Cosine / Dot / Manhattan）解析为 {@link Distance}；
     * 空白或未知类型兜底为 {@link Distance#OTHER}。
     */
    private static Distance fromQdrant(String qdrant) {
        if (qdrant == null || qdrant.isBlank()) {
            return Distance.OTHER;
        }
        return switch (qdrant.trim().toLowerCase()) {
            case "cosine" -> Distance.COSINE;
            case "euclid" -> Distance.EUCLID;
            case "dot" -> Distance.DOT;
            case "manhattan" -> Distance.MANHATTAN;
            default -> Distance.OTHER;
        };
    }

    /**
     * 由 {@link Distance} 映射回向量库客户端枚举；未知类型（含 {@link Distance#OTHER}）返回 null。
     */
    private static Collections.Distance toQdrant(Distance distance) {
        return switch (distance) {
            case COSINE -> Collections.Distance.Cosine;
            case EUCLID -> Collections.Distance.Euclid;
            case DOT -> Collections.Distance.Dot;
            case MANHATTAN -> Collections.Distance.Manhattan;
            default -> null;
        };
    }
}
