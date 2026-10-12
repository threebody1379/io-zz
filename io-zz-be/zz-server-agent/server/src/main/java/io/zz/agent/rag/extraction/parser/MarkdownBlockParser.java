package io.zz.agent.rag.extraction.parser;

import io.zz.agent.rag.extraction.parser.model.BlockType;
import io.zz.agent.rag.extraction.parser.model.ContentBlock;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把 Docling 输出的 Markdown 还原为结构化块（标题 / 表格 / 段落），
 * 使结构化分片策略对 Docling 解析结果同样可用。
 */
final class MarkdownBlockParser {

    /** ATX 标题：#{1,6} 空格 标题文本 */
    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.+?)\\s*#*\\s*$");

    /** 表格分隔行：| ---: | :---: | --- |（含无竖线包围形式） */
    private static final Pattern TABLE_SEPARATOR = Pattern.compile("^\\s*\\|?[\\s:|-]+\\|?\\s*$");

    /** 水平分割线 */
    private static final Pattern HORIZONTAL_RULE = Pattern.compile("^\\s*([-*_])\\1{2,}\\s*$");

    private MarkdownBlockParser() {
    }

    static List<ContentBlock> parse(String markdown) {
        List<ContentBlock> blocks = new ArrayList<>();
        if (markdown == null || markdown.isBlank()) {
            return blocks;
        }
        StringBuilder paragraph = new StringBuilder();
        List<String> tableLines = new ArrayList<>();
        boolean inCodeFence = false;

        for (String rawLine : markdown.split("\\r?\\n", -1)) {
            String line = rawLine.stripTrailing();
            String trimmed = line.strip();

            if (trimmed.startsWith("```")) {
                inCodeFence = !inCodeFence;
                appendLine(paragraph, line);
                continue;
            }
            if (inCodeFence) {
                appendLine(paragraph, line);
                continue;
            }

            if (trimmed.isEmpty()) {
                flush(blocks, BlockType.PARAGRAPH, paragraph, 0);
                flushTable(blocks, tableLines);
                continue;
            }

            Matcher heading = HEADING.matcher(trimmed);
            if (heading.matches()) {
                flush(blocks, BlockType.PARAGRAPH, paragraph, 0);
                flushTable(blocks, tableLines);
                blocks.add(ContentBlock.builder()
                        .type(BlockType.HEADING)
                        .level(heading.group(1).length())
                        .text(heading.group(2).strip())
                        .build());
                continue;
            }

            if (trimmed.startsWith("|")) {
                if (TABLE_SEPARATOR.matcher(trimmed).matches()) {
                    // 表头与表体之间的分隔行，不成块
                    continue;
                }
                flush(blocks, BlockType.PARAGRAPH, paragraph, 0);
                tableLines.add(trimmed);
                continue;
            }

            flushTable(blocks, tableLines);
            if (HORIZONTAL_RULE.matcher(trimmed).matches()) {
                continue;
            }
            appendLine(paragraph, trimmed);
        }
        flush(blocks, BlockType.PARAGRAPH, paragraph, 0);
        flushTable(blocks, tableLines);
        return blocks;
    }

    private static void appendLine(StringBuilder paragraph, String line) {
        if (!paragraph.isEmpty()) {
            paragraph.append('\n');
        }
        paragraph.append(line);
    }

    private static void flushTable(List<ContentBlock> blocks, List<String> tableLines) {
        if (tableLines.isEmpty()) {
            return;
        }
        blocks.add(ContentBlock.builder()
                .type(BlockType.TABLE)
                .text(String.join("\n", tableLines))
                .build());
        tableLines.clear();
    }

    private static void flush(List<ContentBlock> blocks, BlockType type, StringBuilder buffer, int level) {
        if (buffer.isEmpty()) {
            return;
        }
        String value = buffer.toString().strip();
        if (!value.isEmpty()) {
            blocks.add(ContentBlock.builder().type(type).text(value).level(level).build());
        }
        buffer.setLength(0);
    }
}
