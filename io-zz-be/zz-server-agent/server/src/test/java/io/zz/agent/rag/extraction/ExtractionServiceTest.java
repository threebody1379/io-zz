package io.zz.agent.rag.extraction;

import io.zz.agent.rag.extraction.parser.model.ParserType;
import io.zz.agent.rag.extraction.parser.TikaDocumentParser;
import io.zz.agent.rag.extraction.splitter.model.ChunkConfig;
import io.zz.agent.rag.extraction.splitter.model.ChunkStrategy;
import io.zz.agent.rag.extraction.splitter.RecursiveCharacterTextChunker;
import io.zz.agent.rag.extraction.splitter.SentenceTextChunker;
import io.zz.agent.rag.extraction.splitter.StructuredTikaChunker;
import io.zz.agent.rag.extraction.splitter.model.TextChunk;
import io.zz.agent.rag.extraction.splitter.TokenTextChunker;
import io.zz.infra.oss.api.OssApi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link ExtractionServiceImpl} 的选择 / 校验 / 解析分片串联逻辑（不启动 Spring 容器）。
 */
class ExtractionServiceTest {

    private ExtractionService service;

    private static OssApi stubOssApi() {
        return new OssApi() {
            @Override
            public UploadResp putByteObject(UploadByteReq uploadReq) {
                throw new UnsupportedOperationException();
            }

            @Override
            public UploadResp putFileObject(UploadFileReq uploadReq) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Map<String, String> getObjectUrls(GetUrlsReq req) {
                throw new UnsupportedOperationException();
            }
        };
    }

    @BeforeEach
    void setUp() {
        service = new ExtractionServiceImpl(stubOssApi(),
                List.of(new TikaDocumentParser()),
                List.of(new TokenTextChunker(), new RecursiveCharacterTextChunker(),
                        new SentenceTextChunker(), new StructuredTikaChunker()));
        ((ExtractionServiceImpl) service).init();
    }

    @Test
    void split_assignsSequentialIndex() {
        String text = "默认策略验证内容。".repeat(200);
        List<TextChunk> chunks = service.split(text,
                ChunkStrategy.RECURSIVE_CHARACTER, ChunkConfig.of(1000, 200));

        assertThat(chunks).hasSizeGreaterThan(1);
        for (int i = 0; i < chunks.size(); i++) {
            assertThat(chunks.get(i).getIndex()).isEqualTo(i);
        }
    }

    @Test
    void split_tokenStrategy() {
        String text = "word ".repeat(2000);
        List<TextChunk> chunks = service.split(text, ChunkStrategy.TOKEN, ChunkConfig.of(512, 64));
        assertThat(chunks).hasSizeGreaterThan(1);
    }

    @Test
    void extract_usesDocumentParseAndChunkConfig() {
        String html = """
                <html><head><meta charset="UTF-8"></head><body>
                <h1>章节标题</h1><p>%s</p>
                </body></html>
                """.formatted("正文内容需要足够长以触发多片切分逻辑。".repeat(30));

        ExtractionResult result = service.extract(
                new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)),
                "policy.html",
                ParserType.TIKA, null,
                ChunkStrategy.STRUCTURED, ChunkConfig.of(200, 30));

        assertThat(result.getDocument().getParserType()).isEqualTo(ParserType.TIKA);
        assertThat(result.getOptions().getStrategy()).isEqualTo(ChunkStrategy.STRUCTURED);
        assertThat(result.getOptions().getChunkSize()).isEqualTo(200);
        assertThat(result.getChunks()).isNotEmpty();
        assertThat(result.getChunks().get(0).getIndex()).isZero();
        assertThat(result.getChunks()).allSatisfy(c -> assertThat(c.getText()).contains("章节标题"));
    }

    @Test
    void split_rejectsInvalidOverlap() {
        assertThatThrownBy(() -> service.split("abc", ChunkStrategy.TOKEN, ChunkConfig.of(10, 20)))
                .hasMessageContaining("overlap");
    }

    @Test
    void split_rejectsNullStrategy() {
        assertThatThrownBy(() -> service.split("abc", null, ChunkConfig.of(10, 0)))
                .hasMessageContaining("分片策略");
    }

    @Test
    void extract_rejectsNullParserType() {
        assertThatThrownBy(() -> service.extract(
                new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8)),
                "a.txt", null, null, ChunkStrategy.TOKEN, ChunkConfig.of(10, 0)))
                .hasMessageContaining("解析器类型");
    }

    @Test
    void extract_rejectsDoclingWithoutBaseUrl() {
        assertThatThrownBy(() -> service.extract(
                new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8)),
                "a.txt", ParserType.DOCLING, null, ChunkStrategy.TOKEN, ChunkConfig.of(10, 0)))
                .hasMessageContaining("解析配置");
    }

    @Test
    void split_rejectsNullChunkConfig() {
        assertThatThrownBy(() -> service.split("abc", ChunkStrategy.TOKEN, null))
                .hasMessageContaining("分片配置");
    }
}
