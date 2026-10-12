package io.zz.agent.rag.extraction.splitter;

import io.zz.agent.rag.extraction.parser.model.BlockType;
import io.zz.agent.rag.extraction.parser.model.ContentBlock;
import io.zz.agent.rag.extraction.parser.model.ParseResult;
import io.zz.agent.rag.extraction.splitter.model.ChunkStrategy;
import io.zz.agent.rag.extraction.splitter.model.SplitOptions;
import io.zz.agent.rag.extraction.splitter.model.TextChunk;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 结构化标签分片：依据解析器输出的标题层级 / 页边界 / 表格标签切分。
 * <p>
 * 切分规则：
 * <ul>
 *   <li>标题不参与正文拼接，而是维护标题栈（层级路径），每个内容块产出的分片都在文首
 *       携带「一级 &gt; 二级」标题路径，并写入 {@code heading} 元数据，提升检索可读性与召回；</li>
 *   <li>段落 / 列表项在同一标题路径下按目标长度贪心聚合成片，跨页自动成段以保证页码溯源准确；</li>
 *   <li>表格独立成片（保持行完整），超过目标长度时按行拆分，单行仍超长再按字符滑窗；</li>
 *   <li>无法再聚合的超长段落按字符滑窗兜底；结构信息缺失（纯文本解析）时
 *       退化为 {@link RecursiveCharacterTextChunker}。</li>
 * </ul>
 * 适合格式规范、带表格且需要页码 / 章节溯源的合同、手册、制度文档。
 */
@Component
public class StructuredTikaChunker implements TextChunker {

    /** 结构缺失时的兜底分片器（无状态，直接复用） */
    private final RecursiveCharacterTextChunker fallback = new RecursiveCharacterTextChunker();

    @Override
    public ChunkStrategy strategy() {
        return ChunkStrategy.STRUCTURED;
    }

    @Override
    public List<TextChunk> chunk(ParseResult document, SplitOptions options) {
        List<ContentBlock> blocks = document.getBlocks();
        if (blocks == null || blocks.isEmpty()) {
            return fallback.chunk(document, options);
        }
        int chunkSize = options.getChunkSize();
        int overlap = options.getOverlap();

        List<TextChunk> chunks = new ArrayList<>();
        // 标题栈：栈顶为当前标题层级路径
        Deque<Heading> crumb = new ArrayDeque<>();
        StringBuilder body = new StringBuilder();
        int bodyPage = 0;

        for (ContentBlock block : blocks) {
            switch (block.getType()) {
                case HEADING -> {
                    flushBody(chunks, body, crumb, bodyPage, chunkSize, overlap);
                    bodyPage = 0;
                    while (!crumb.isEmpty() && crumb.peekLast().level() >= block.getLevel()) {
                        crumb.pollLast();
                    }
                    crumb.addLast(new Heading(block.getLevel(), block.getText()));
                }
                case TABLE -> {
                    flushBody(chunks, body, crumb, bodyPage, chunkSize, overlap);
                    bodyPage = 0;
                    emitTable(chunks, block, crumb, chunkSize, overlap);
                }
                case PARAGRAPH, LIST_ITEM -> {
                    // 跨页先成段，保证每片页码归属单一
                    int blockPage = block.getPage();
                    if (body.length() > 0 && blockPage > 0 && bodyPage > 0 && blockPage != bodyPage) {
                        flushBody(chunks, body, crumb, bodyPage, chunkSize, overlap);
                        bodyPage = blockPage;
                    }
                    if (body.length() == 0) {
                        bodyPage = blockPage;
                    }
                    appendContentBlock(chunks, body, crumb, block, chunkSize, overlap);
                }
                default -> {
                }
            }
        }
        flushBody(chunks, body, crumb, bodyPage, chunkSize, overlap);
        return chunks;
    }

    /**
     * 把段落 / 列表块追加进当前片缓冲；当前块加入后超限或块自身超长时结算 / 硬切。
     */
    private void appendContentBlock(List<TextChunk> chunks, StringBuilder body, Deque<Heading> crumb,
                                    ContentBlock block, int chunkSize, int overlap) {
        String prefix = crumbPrefix(crumb, chunkSize);
        int capacity = chunkSize - prefix.length();
        String separator = block.getType() == BlockType.LIST_ITEM ? "\n" : "\n\n";

        if (body.length() > 0 && body.length() + separator.length() + block.getText().length() > capacity) {
            flushBody(chunks, body, crumb, block.getPage(), chunkSize, overlap);
        }
        if (block.getText().length() > capacity) {
            // 单块超长：字符滑窗切分后逐片加标题前缀产出
            for (String piece : ChunkSupport.hardWrap(block.getText(), capacity, overlap)) {
                chunks.add(buildChunk(prefix + piece, crumb, block.getPage(), "text"));
            }
            return;
        }
        if (body.length() > 0) {
            body.append(separator);
        }
        body.append(block.getText());
    }

    /**
     * 结算缓冲中的正文为一个分片。
     */
    private void flushBody(List<TextChunk> chunks, StringBuilder body, Deque<Heading> crumb,
                           int page, int chunkSize, int overlap) {
        if (body.length() == 0) {
            return;
        }
        String prefix = crumbPrefix(crumb, chunkSize);
        chunks.add(buildChunk(prefix + body.toString().strip(), crumb, page, "text"));
        body.setLength(0);
    }

    /**
     * 表格独立成片：按行贪心聚合，保持行完整；单行超长时字符滑窗兜底。
     */
    private void emitTable(List<TextChunk> chunks, ContentBlock table, Deque<Heading> crumb,
                           int chunkSize, int overlap) {
        String prefix = crumbPrefix(crumb, chunkSize);
        int capacity = chunkSize - prefix.length();
        String[] rows = table.getText().split("\n");

        StringBuilder tableChunk = new StringBuilder();
        for (String row : rows) {
            if (row.strip().isEmpty()) {
                continue;
            }
            if (row.length() > capacity) {
                if (tableChunk.length() > 0) {
                    chunks.add(buildChunk(prefix + tableChunk.toString().strip(), crumb, table.getPage(), "table"));
                    tableChunk.setLength(0);
                }
                for (String piece : ChunkSupport.hardWrap(row, capacity, overlap)) {
                    chunks.add(buildChunk(prefix + piece, crumb, table.getPage(), "table"));
                }
                continue;
            }
            if (tableChunk.length() > 0 && tableChunk.length() + 1 + row.length() > capacity) {
                chunks.add(buildChunk(prefix + tableChunk.toString().strip(), crumb, table.getPage(), "table"));
                tableChunk.setLength(0);
            }
            if (tableChunk.length() > 0) {
                tableChunk.append('\n');
            }
            tableChunk.append(row);
        }
        if (tableChunk.length() > 0) {
            chunks.add(buildChunk(prefix + tableChunk.toString().strip(), crumb, table.getPage(), "table"));
        }
    }

    /**
     * 标题路径前缀，如 {@code "第一章 > 3.2 接口\n"}；路径过长（单片放不下）时降级为不加前缀，
     * 标题路径仍保留在元数据中。
     */
    private String crumbPrefix(Deque<Heading> crumb, int chunkSize) {
        if (crumb.isEmpty()) {
            return "";
        }
        StringBuilder path = new StringBuilder();
        for (Heading heading : crumb) {
            if (path.length() > 0) {
                path.append(" > ");
            }
            path.append(heading.title());
        }
        String prefix = path + "\n";
        return prefix.length() < chunkSize ? prefix : "";
    }

    private TextChunk buildChunk(String text, Deque<Heading> crumb, int page, String blockType) {
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("blockType", blockType);
        if (!crumb.isEmpty()) {
            StringBuilder path = new StringBuilder();
            for (Heading heading : crumb) {
                if (path.length() > 0) {
                    path.append(" > ");
                }
                path.append(heading.title());
            }
            metadata.put("heading", path.toString());
        }
        if (page > 0) {
            metadata.put("page", page);
        }
        return TextChunk.builder().text(text).metadata(metadata).build();
    }

    private record Heading(int level, String title) {
    }
}
