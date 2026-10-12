package io.zz.agent.rag.extraction;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import io.zz.agent.rag.extraction.parser.model.BlockType;
import io.zz.agent.rag.extraction.parser.model.ContentBlock;
import io.zz.agent.rag.extraction.parser.model.ParseResult;
import io.zz.agent.rag.extraction.parser.TikaDocumentParser;
import io.zz.agent.rag.extraction.splitter.model.ChunkStrategy;
import io.zz.agent.rag.extraction.splitter.RecursiveCharacterTextChunker;
import io.zz.agent.rag.extraction.splitter.SentenceTextChunker;
import io.zz.agent.rag.extraction.splitter.model.SplitOptions;
import io.zz.agent.rag.extraction.splitter.StructuredTikaChunker;
import io.zz.agent.rag.extraction.splitter.model.TextChunk;
import io.zz.agent.rag.extraction.splitter.TokenTextChunker;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 文档解析与分片核心行为单测（不启动 Spring 容器）。
 */
class ExtractionChunkerTest {

    private final RecursiveCharacterTextChunker recursive = new RecursiveCharacterTextChunker();
    private final SentenceTextChunker sentence = new SentenceTextChunker();
    private final TokenTextChunker token = new TokenTextChunker();
    private final StructuredTikaChunker structured = new StructuredTikaChunker();
    private final TikaDocumentParser tika = new TikaDocumentParser();

    private static ParseResult doc(String text) {
        return ParseResult.builder().text(text).build();
    }

    // ================= RecursiveCharacterTextChunker =================

    @Test
    void recursive_splitsChineseText_withoutLosingContent() {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 20; i++) {
            sb.append("第").append(i).append("条：这是用于验证递归字符分片行为的中文条款内容，语句完整且长度适中。\n");
        }
        String text = sb.toString();

        List<TextChunk> chunks = recursive.chunk(doc(text), SplitOptions.of(ChunkStrategy.RECURSIVE_CHARACTER, 80, 15));

        assertThat(chunks).hasSizeGreaterThan(1);
        // 单片不超过 目标长度 + 重叠（重叠上下文可能让片长略超目标值）
        assertThat(chunks).allSatisfy(c -> assertThat(c.getText().length()).isLessThanOrEqualTo(95));
        // 无内容丢失：每个原句都能在某个分片中完整找到
        for (int i = 1; i <= 20; i++) {
            String clause = "第" + i + "条";
            assertThat(chunks).anyMatch(c -> c.getText().contains(clause));
        }
        // 片间存在重叠上下文
        assertThat(chunks.get(1).getText()).contains(chunks.get(0).getText()
                .substring(chunks.get(0).getText().length() - 10).replaceAll("[，。：]", ""));
    }

    @Test
    void recursive_hardWrapsLongTokenlessString() {
        String text = "a".repeat(500);
        List<TextChunk> chunks = recursive.chunk(doc(text), SplitOptions.of(ChunkStrategy.RECURSIVE_CHARACTER, 100, 20));
        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks).allSatisfy(c -> assertThat(c.getText()).hasSizeLessThanOrEqualTo(100));
    }

    // ================= SentenceTextChunker =================

    @Test
    void sentence_keepsSentencesWhole() {
        String text = "公司实行双休制度。员工应按时上下班。请假需要提前一天申请。年假最少提前三天申请。"
                + "出差报销需附发票。加班可申请调休。";
        List<TextChunk> chunks = sentence.chunk(doc(text), SplitOptions.of(ChunkStrategy.SENTENCE, 30, 8));

        assertThat(chunks).hasSizeGreaterThan(1);
        // 每片都在句子边界结束，不切断句子
        assertThat(chunks).allSatisfy(c -> assertThat(c.getText())
                .matches(t -> t.strip().matches(".*[。！？!?…]")));
        // 每片都能在原文中找到（无重排 / 无截断碎片）
        assertThat(chunks).allSatisfy(c -> assertThat(text).contains(c.getText()
                // 去掉重叠带入的句末标点前后的空白，容忍聚合边界
                .strip()));
    }

    // ================= TokenTextChunker =================

    @Test
    void token_slidingWindowWithOverlap() {
        Encoding encoding = Encodings.newLazyEncodingRegistry().getEncoding(EncodingType.CL100K_BASE);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 300; i++) {
            sb.append("word").append(i).append(' ');
        }
        List<TextChunk> chunks = token.chunk(doc(sb.toString()), SplitOptions.of(ChunkStrategy.TOKEN, 30, 5));

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks).allSatisfy(c ->
                assertThat(encoding.countTokens(c.getText())).isLessThanOrEqualTo(30));

        // 第二片的前 5 个 token 与第一片最后 5 个 token 相同（滑窗重叠）
        List<Integer> first = encoding.encode(chunks.get(0).getText()).boxed();
        List<Integer> second = encoding.encode(chunks.get(1).getText()).boxed();
        assertThat(second.subList(0, 5)).containsExactlyElementsOf(first.subList(first.size() - 5, first.size()));
    }

    // ================= StructuredTikaChunker =================

    @Test
    void structured_followsHeadingPath_andIsolatesTables() {
        List<ContentBlock> blocks = new ArrayList<>();
        blocks.add(ContentBlock.builder().type(BlockType.HEADING).level(1).text("第一章 总则").build());
        blocks.add(ContentBlock.builder().type(BlockType.PARAGRAPH).page(1)
                .text("第一条 " + "总则内容。".repeat(10)).build());
        blocks.add(ContentBlock.builder().type(BlockType.PARAGRAPH).page(1)
                .text("第二条 " + "另一条内容。".repeat(10)).build());
        blocks.add(ContentBlock.builder().type(BlockType.HEADING).level(1).text("第二章 附表").build());
        blocks.add(ContentBlock.builder().type(BlockType.TABLE).page(2)
                .text("| 姓名 | 部门 |\n| 张三 | 研发 |\n| 李四 | 产品 |").build());
        ParseResult parseResult = ParseResult.builder().blocks(blocks).build();

        List<TextChunk> chunks = structured.chunk(parseResult, SplitOptions.of(ChunkStrategy.STRUCTURED, 80, 10));

        assertThat(chunks).isNotEmpty();
        // 第一章的分片文首携带标题路径，metadata 记录 heading/page
        List<TextChunk> chapterOne = chunks.stream()
                .filter(c -> "第一章 总则".equals(c.getMetadata().get("heading")))
                .toList();
        assertThat(chapterOne).isNotEmpty();
        assertThat(chapterOne).allSatisfy(c -> {
            assertThat(c.getText()).startsWith("第一章 总则\n");
            assertThat(c.getMetadata().get("page")).isEqualTo(1);
        });

        // 表格独立成片，不与正文混在一起
        List<TextChunk> tableChunks = chunks.stream()
                .filter(c -> "table".equals(c.getMetadata().get("blockType")))
                .toList();
        assertThat(tableChunks).isNotEmpty();
        String tableText = tableChunks.stream().map(TextChunk::getText).reduce("", String::concat);
        assertThat(tableText).contains("张三").contains("李四").contains("第二章 附表");
        assertThat(tableText).doesNotContain("第一条");
    }

    @Test
    void structured_fallsBackToRecursiveWithoutBlocks() {
        String text = "无结构信息的纯文本内容，".repeat(50);
        List<TextChunk> chunks = structured.chunk(doc(text), SplitOptions.of(ChunkStrategy.STRUCTURED, 100, 10));
        assertThat(chunks).hasSizeGreaterThan(1);
    }

    // ================= TikaDocumentParser =================

    @Test
    void tika_extractsTextAndStructuredBlocksFromHtml() {
        String html = """
                <html><head><meta charset="UTF-8"></head><body>
                <h1>标题A</h1>
                <p>第一段正文内容。</p>
                <h2>小节标题</h2>
                <p>第二段正文。</p>
                <table><tr><td>姓名</td><td>部门</td></tr><tr><td>张三</td><td>研发</td></tr></table>
                </body></html>
                """;
        ParseResult result = tika.parse(new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)), "test.html", null);

        assertThat(result.getParserType().name()).isEqualTo("TIKA");
        assertThat(result.getContentType()).contains("html");
        assertThat(result.getText()).contains("标题A").contains("第一段正文内容").contains("张三");

        List<String> headings = result.getBlocks().stream()
                .filter(b -> b.getType() == BlockType.HEADING).map(ContentBlock::getText).toList();
        assertThat(headings).contains("标题A", "小节标题");

        ContentBlock table = result.getBlocks().stream()
                .filter(b -> b.getType() == BlockType.TABLE).findFirst().orElseThrow();
        assertThat(table.getText()).contains("张三").contains("研发");
    }

    @Test
    void tika_plainTextKeepsContent() {
        String content = "这是一份纯文本。\n第二行内容。\n";
        ParseResult result = tika.parse(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)), "test.txt", null);
        assertThat(result.getText()).contains("纯文本").contains("第二行");
        assertThat(result.getBlocks()).isNotEmpty();
    }
}
