package io.zz.agent.rag;

import io.qdrant.client.QdrantClient;
import io.qdrant.client.QdrantGrpcClient;
import io.qdrant.client.grpc.Collections.Distance;
import io.qdrant.client.grpc.Collections.VectorParams;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.qdrant.QdrantVectorStore;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RAG 向量库（Qdrant）检索链路测试：写入文档 → 相似度检索。
 * <p>
 * 与生产链路一致：{@link QdrantVectorStore} 由 {@code QdrantClient} + {@link EmbeddingModel} 手工构建
 * （对应 {@code QdrantDatasourceImpl#getVectorStore}），文档带 metadata 写入
 * （对应 {@code AddDocumentHandler#ingest}），检索走 {@link SearchRequest}（对应 {@code RAGAgentHook#retrieve}）。
 * <p>
 * 使用确定性的本地 {@link FixedEmbeddingModel}（不依赖外部向量服务），能稳定复现
 * 「写入成功但检索不到相似文档」这类问题。定位要点：
 * <ul>
 *     <li>写入后先校验 collection 的 points_count，排除「压根没写进去」；</li>
 *     <li>阈值 0.0 兜底检索：只要能查到，说明写入/检索链路本身 OK，问题多在阈值或 distance 语义；</li>
 *     <li>Qdrant 的 {@code score_threshold} 与 distance 强相关：COSINE 下分数即余弦相似度（越大越像），
 *     检索正常；EUCLID 下即使阈值取 0.0（Spring AI 语义上的「接受全部」）也会把结果全部过滤掉，
 *     即 EUCLID 集合永远检索不到内容——见 {@link #euclidDistanceReturnsNothing()}。</li>
 * </ul>
 * <p>
 * 依赖本地 Qdrant（见 {@code PODMAN_ENV.md}）。连接参数可用环境变量覆盖：
 * {@code QDRANT_HOST}（默认 127.0.0.1）、{@code QDRANT_PORT}（默认 6334）、{@code QDRANT_API_KEY}（默认空）。
 * 未检测到可用 Qdrant 时整类跳过（不会让 CI 变红）。
 */
class QdrantVectorStoreRagTest {

    private static final String HOST = System.getenv().getOrDefault("QDRANT_HOST", "127.0.0.1");
    private static final int PORT = Integer.parseInt(System.getenv().getOrDefault("QDRANT_PORT", "6334"));
    private static final String API_KEY = System.getenv().getOrDefault("QDRANT_API_KEY", "");
    /**
     * 固定向量维度：只验证检索链路，与真实嵌入模型维度无关（生产用 collection.embeddingDim，通常 1024）。
     */
    private static final int DIMENSIONS = 64;

    private static final String TARGET = "苹果是一种常见的水果，富含维生素和膳食纤维。";

    private static QdrantClient client;

    private final EmbeddingModel embeddingModel = new FixedEmbeddingModel(DIMENSIONS);
    private final String collectionName = "rag_vs_test_" + System.nanoTime();

    @BeforeAll
    static void connect() {
        client = connectClient();
        Assumptions.assumeTrue(client != null,
                "未检测到可用 Qdrant(" + HOST + ":" + PORT + ")，跳过；请先按 PODMAN_ENV.md 启动，"
                        + "如需鉴权请设置环境变量 QDRANT_API_KEY");
    }

    @AfterAll
    static void disconnect() {
        if (client != null) {
            client.close();
        }
    }

    @AfterEach
    void deleteCollection() throws Exception {
        if (client == null || !collectionExists()) {
            return;
        }
        client.deleteCollectionAsync(collectionName).get(10, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("写入后按完全相同文本检索，应命中自身（COSINE，阈值 0.0）")
    void shouldHitExactDocument() throws Exception {
        createCollection(Distance.Cosine);
        VectorStore vectorStore = newVectorStore();
        vectorStore.add(List.of(
                document(TARGET),
                document("Qdrant 是一个高性能的向量数据库，支持相似度检索。"),
                document("今天天气晴朗，适合户外运动。")));

        // 先确认真的写进去了（points_count 对不上说明写入环节有问题）
        assertThat(pointsCount()).isEqualTo(3);

        List<Document> hits = vectorStore.similaritySearch(SearchRequest.builder()
                .query(TARGET)
                .topK(3)
                .similarityThreshold(0.0)
                .build());

        assertThat(hits).as("阈值 0.0 时应能检索到结果").isNotEmpty();
        assertThat(hits.get(0).getText()).as("完全相同的文本应排在首位").isEqualTo(TARGET);
        assertThat(hits.get(0).getScore()).as("相同文本的余弦相似度应接近 1").isGreaterThanOrEqualTo(0.99);
    }

    @Test
    @DisplayName("阈值语义：COSINE 下高阈值只保留高相似度结果")
    void shouldRespectSimilarityThreshold() throws Exception {
        createCollection(Distance.Cosine);
        VectorStore vectorStore = newVectorStore();
        vectorStore.add(List.of(
                document(TARGET),
                document("Qdrant 是一个高性能的向量数据库，支持相似度检索。")));

        List<Document> acceptAll = vectorStore.similaritySearch(SearchRequest.builder()
                .query(TARGET).topK(10).similarityThreshold(0.0).build());
        List<Document> strict = vectorStore.similaritySearch(SearchRequest.builder()
                .query(TARGET).topK(10).similarityThreshold(0.99).build());

        assertThat(acceptAll).as("阈值 0.0 应召回全部候选").hasSize(2);
        assertThat(strict).as("阈值 0.99 只保留与查询几乎一致的文档").hasSize(1);
        assertThat(strict.get(0).getText()).isEqualTo(TARGET);
    }

    @Test
    @DisplayName("topK 限制返回条数")
    void shouldRespectTopK() throws Exception {
        createCollection(Distance.Cosine);
        VectorStore vectorStore = newVectorStore();
        vectorStore.add(List.of(
                document("苹果是一种常见的水果。"),
                document("香蕉是一种常见的水果。"),
                document("橙子是一种常见的水果。")));

        List<Document> hits = vectorStore.similaritySearch(SearchRequest.builder()
                .query("苹果是一种常见的水果。")
                .topK(2)
                .similarityThreshold(0.0)
                .build());

        assertThat(hits).hasSize(2);
    }

    @Test
    @DisplayName("EUCLID 距离下 Qdrant 检索恒为空（「查不到相似文档」的典型原因）")
    void euclidDistanceReturnsNothing() throws Exception {
        createCollection(Distance.Euclid);
        VectorStore vectorStore = newVectorStore();
        vectorStore.add(List.of(
                document(TARGET),
                document("Qdrant 是一个高性能的向量数据库，支持相似度检索。")));

        // 已确认写入成功
        assertThat(pointsCount()).isEqualTo(2);

        // Spring AI 固定把 similarityThreshold 作为 Qdrant 的 score_threshold 下发；
        // COSINE 下 0.0 = 接受全部，但 EUCLID 的分数口径不同，0.0 会把结果全部过滤掉。
        // 因此集合若配成 EUCLID，检索永远返回空 —— 与写入、embedding、topK 均无关。
        List<Document> hits = vectorStore.similaritySearch(SearchRequest.builder()
                .query(TARGET).topK(10).similarityThreshold(0.0).build());

        assertThat(hits)
                .as("EUCLID 下即使阈值 0.0（Spring AI「接受全部」语义）也查不到任何文档")
                .isEmpty();

        // Spring AI 的 SearchRequest 强制 similarityThreshold ∈ [0,1]，负阈值会抛 IllegalArgumentException，
        // 因此没有「关掉 scoreThreshold」的口子：距离型度量（EUCLID/MANHATTAN）在 QdrantVectorStore 下恒为空。
        // 结论：集合距离应使用 COSINE（或 DOT），否则检索不可用。
        assertThatThrownBy(() -> SearchRequest.builder().query(TARGET).topK(10).similarityThreshold(-1.0).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Similarity threshold must be in [0,1] range");
    }

    private void createCollection(Distance distance) throws Exception {
        client.createCollectionAsync(collectionName, VectorParams.newBuilder()
                .setSize(DIMENSIONS)
                .setDistance(distance)
                .build()).get(10, TimeUnit.SECONDS);
    }

    private boolean collectionExists() throws Exception {
        return client.listCollectionsAsync().get(5, TimeUnit.SECONDS).contains(collectionName);
    }

    private VectorStore newVectorStore() {
        // 与 QdrantDatasourceImpl#getVectorStore 保持一致的构建方式
        return QdrantVectorStore.builder(client, embeddingModel)
                .collectionName(collectionName)
                .initializeSchema(false)
                .build();
    }

    private Document document(String text) {
        return Document.builder()
                .text(text)
                .metadata(Map.of("source", "unit-test"))
                .build();
    }

    private long pointsCount() throws Exception {
        return client.getCollectionInfoAsync(collectionName).get(5, TimeUnit.SECONDS).getPointsCount();
    }

    /**
     * 依次尝试「显式 apiKey → 无鉴权 → 本地默认 apiKey」连接，返回首个可用连接；全部失败返回 null。
     */
    private static QdrantClient connectClient() {
        List<String> candidates = new ArrayList<>();
        if (StringUtils.hasText(API_KEY)) {
            candidates.add(API_KEY);
        } else {
            candidates.add("");
            candidates.add("zz@2026");
        }
        for (String apiKey : candidates) {
            QdrantGrpcClient.Builder builder = QdrantGrpcClient.newBuilder(HOST, PORT, false);
            if (StringUtils.hasText(apiKey)) {
                builder.withApiKey(apiKey);
            }
            QdrantClient candidate = new QdrantClient(builder.build());
            try {
                candidate.listCollectionsAsync().get(3, TimeUnit.SECONDS);
                return candidate;
            } catch (Exception e) {
                candidate.close();
            }
        }
        return null;
    }

    /**
     * 确定性向量模型：把文本按字符 bigram 哈希到固定维度并做 L2 归一化。
     * 相同文本 → 完全相同向量（余弦 1.0，欧氏距离 0），文本越接近余弦越高；不访问任何外部服务。
     */
    static final class FixedEmbeddingModel implements EmbeddingModel {

        private final int dimensions;

        FixedEmbeddingModel(int dimensions) {
            this.dimensions = dimensions;
        }

        @Override
        public EmbeddingResponse call(EmbeddingRequest request) {
            List<Embedding> embeddings = new ArrayList<>();
            List<String> inputs = request.getInstructions();
            for (int i = 0; i < inputs.size(); i++) {
                embeddings.add(new Embedding(embedText(inputs.get(i)), i));
            }
            return new EmbeddingResponse(embeddings);
        }

        @Override
        public float[] embed(Document document) {
            return embedText(document.getText());
        }

        @Override
        public int dimensions() {
            return dimensions;
        }

        private float[] embedText(String text) {
            float[] vector = new float[dimensions];
            if (!StringUtils.hasText(text)) {
                return vector;
            }
            String normalized = text.trim();
            for (int i = 0; i < normalized.length(); i++) {
                int hash = normalized.charAt(i) * 31;
                if (i + 1 < normalized.length()) {
                    hash = hash * 31 + normalized.charAt(i + 1);
                }
                vector[Math.floorMod(hash, dimensions)] += 1f;
            }
            double norm = 0;
            for (float value : vector) {
                norm += value * value;
            }
            if (norm > 0) {
                float inverse = (float) (1.0 / Math.sqrt(norm));
                for (int i = 0; i < dimensions; i++) {
                    vector[i] *= inverse;
                }
            }
            return vector;
        }
    }
}
