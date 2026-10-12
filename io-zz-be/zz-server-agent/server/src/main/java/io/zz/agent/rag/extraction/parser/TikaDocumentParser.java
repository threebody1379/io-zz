package io.zz.agent.rag.extraction.parser;

import io.zz.agent.rag.extraction.parser.model.BlockType;
import io.zz.agent.rag.extraction.parser.model.ContentBlock;
import io.zz.agent.rag.extraction.parser.model.ParseConfig;
import io.zz.agent.rag.extraction.parser.model.ParseResult;
import io.zz.agent.rag.extraction.parser.model.ParserType;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.extern.slf4j.Slf4j;
import org.apache.tika.exception.TikaException;
import org.apache.tika.metadata.HttpHeaders;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.springframework.stereotype.Component;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 基于 Apache Tika 的文档解析器：{@link AutoDetectParser} 自动识别 PDF / DOCX / XLSX / PPTX /
 * TXT / Markdown / HTML 等格式。
 * <p>
 * 解析时同时产出两份视图：
 * <ul>
 *   <li>纯文本：标题、段落保留换行，表格按行展开（单元格以 {@code |} 分隔）；</li>
 *   <li>结构化块：通过自定义 SAX Handler 从 Tika 的 XHTML 事件中提取
 *       {@code h1-h6} 标题、{@code p} 段落、{@code li} 列表项、{@code table} 表格以及
 *       PDF {@code <div class="page">} 页码边界，供结构化分片使用。</li>
 * </ul>
 */
@Slf4j
@Component
public class TikaDocumentParser implements DocumentParser {

    private final AutoDetectParser parser = new AutoDetectParser();

    @Override
    public ParserType type() {
        return ParserType.TIKA;
    }

    @Override
    public ParseResult parse(InputStream input, String filename, ParseConfig config) {
        Zssert.checkNonNull(input, ResultCode.INVALID_PARAMS, "文档输入流不能为空");
        Metadata metadata = new Metadata();
        if (filename != null && !filename.isBlank()) {
            metadata.add(TikaCoreProperties.RESOURCE_NAME_KEY, filename);
        }
        StructuredHandler handler = new StructuredHandler();
        try {
            parser.parse(input, handler, metadata, new ParseContext());
        } catch (IOException | SAXException | TikaException e) {
            throw ResultCode.RUNTIME_EXCEPTION.toException("Tika 文档解析失败: " + filename, e);
        }
        handler.endDocument0();

        List<ContentBlock> blocks = handler.blocks;
        String text = buildText(blocks);
        return ParseResult.builder()
                .filename(filename)
                .contentType(metadata.get(HttpHeaders.CONTENT_TYPE))
                .parserType(ParserType.TIKA)
                .text(text)
                .blocks(blocks)
                .build();
    }

    /**
     * 按块重组纯文本：标题与下文只隔一个换行（保持标题-正文黏连，利于切分与检索），
     * 段落 / 表格之间空一行。
     */
    private static String buildText(List<ContentBlock> blocks) {
        StringBuilder text = new StringBuilder();
        for (ContentBlock block : blocks) {
            String value = block.getText();
            if (value == null || value.isBlank()) {
                continue;
            }
            text.append(value.strip()).append('\n');
            if (block.getType() != BlockType.HEADING) {
                text.append('\n');
            }
        }
        return text.toString().strip();
    }

    /**
     * Tika XHTML 结构化事件处理器：把 SAX 事件收集为 {@link ContentBlock} 序列。
     * <p>
     * Tika 各 Parser 统一输出 XHTML 语义标签：PDF 的页边界为 {@code <div class="page">}，
     * Word / Excel / HTML 的标题与表格输出 {@code h1-h6} / {@code table}。
     */
    private static class StructuredHandler extends DefaultHandler {

        private final List<ContentBlock> blocks = new ArrayList<>();

        /** 当前块缓冲（标题 / 段落 / 列表项） */
        private final StringBuilder buffer = new StringBuilder();

        /** 表格内容缓冲（可能嵌套，最外层 table 结束时成块） */
        private final StringBuilder tableBuffer = new StringBuilder();

        /** 当前标题层级，0 表示不在标题内 */
        private int headingLevel;

        /** table 嵌套深度，>0 时字符写入 tableBuffer */
        private int tableDepth;

        /** script / style 跳过深度，其内字符丢弃 */
        private int skipDepth;

        /** 当前 PDF 页码（从 1 开始；非页结构文档恒为 0） */
        private int page;

        /** 当前块起始页码 */
        private int blockPage;

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attrs) {
            String tag = stripNamespace(qName);
            if (skipDepth > 0) {
                return;
            }
            switch (tag) {
                case "script", "style" -> skipDepth++;
                case "table" -> {
                    if (tableDepth == 0) {
                        tableBuffer.setLength(0);
                    }
                    tableDepth++;
                }
                case "tr" -> {
                    if (tableDepth > 0 && !tableBuffer.isEmpty()) {
                        tableBuffer.append('\n');
                    }
                }
                case "td", "th" -> {
                    if (tableDepth > 0 && !tableBuffer.isEmpty()
                            && tableBuffer.charAt(tableBuffer.length() - 1) != '\n') {
                        tableBuffer.append(" | ");
                    }
                }
                case "br" -> append('\n');
                case "li" -> {
                    buffer.setLength(0);
                    buffer.append("• ");
                    blockPage = currentPage();
                }
                case "p", "div" -> {
                    if (tableDepth == 0) {
                        buffer.append('\n');
                    }
                    if ("page".equals(attrs.getValue("class"))) {
                        page++;
                    }
                }
                default -> {
                    if (tag.length() == 2 && tag.charAt(0) == 'h'
                            && Character.isDigit(tag.charAt(1)) && tableDepth == 0) {
                        int level = Character.digit(tag.charAt(1), 10);
                        if (level >= 1 && level <= 6) {
                            flushBuffer();
                            headingLevel = level;
                            blockPage = currentPage();
                        }
                    }
                }
            }
        }

        @Override
        public void endElement(String uri, String localName, String qName) {
            String tag = stripNamespace(qName);
            if ("script".equals(tag) || "style".equals(tag)) {
                if (skipDepth > 0) {
                    skipDepth--;
                }
                return;
            }
            if (skipDepth > 0) {
                return;
            }
            switch (tag) {
                case "table" -> {
                    tableDepth--;
                    if (tableDepth == 0) {
                        flushTable();
                    }
                }
                case "h1", "h2", "h3", "h4", "h5", "h6" -> {
                    if (headingLevel > 0) {
                        flushBlock(BlockType.HEADING, headingLevel);
                        headingLevel = 0;
                    }
                }
                case "p" -> {
                    if (tableDepth == 0) {
                        flushBlock(BlockType.PARAGRAPH, 0);
                    }
                }
                case "li" -> {
                    if (tableDepth == 0) {
                        flushBlock(BlockType.LIST_ITEM, 0);
                    }
                }
                default -> {
                }
            }
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            if (skipDepth > 0) {
                return;
            }
            append(new String(ch, start, length));
        }

        @Override
        public void ignorableWhitespace(char[] ch, int start, int length) {
            // 忽略缩进类空白，避免噪声块
        }

        /**
         * 文档结束：TXT / Markdown 等纯文本 Parser 不输出 p 标签，兜底把残余字符作为段落成块。
         */
        void endDocument0() {
            if (tableDepth > 0) {
                flushTable();
                tableDepth = 0;
            }
            flushBlock(BlockType.PARAGRAPH, 0);
        }

        private void append(char c) {
            if (tableDepth > 0) {
                tableBuffer.append(c);
            } else {
                buffer.append(c);
            }
        }

        private void append(String s) {
            if (tableDepth > 0) {
                tableBuffer.append(s);
            } else {
                buffer.append(s);
            }
        }

        private void flushBuffer() {
            // 标题开始前，把未归属于任何标签的文本补为段落
            flushBlock(BlockType.PARAGRAPH, 0);
        }

        private void flushBlock(BlockType type, int level) {
            String value = buffer.toString().strip();
            if (!value.isEmpty()) {
                blocks.add(ContentBlock.builder()
                        .type(type)
                        .text(value)
                        .level(level)
                        .page(blockPage)
                        .build());
            }
            buffer.setLength(0);
            blockPage = currentPage();
        }

        private void flushTable() {
            String value = tableBuffer.toString().strip();
            if (!value.isEmpty()) {
                blocks.add(ContentBlock.builder()
                        .type(BlockType.TABLE)
                        .text(value)
                        .page(currentPage())
                        .build());
            }
            tableBuffer.setLength(0);
        }

        private int currentPage() {
            // 位于第一个 page div 之前（如封面元数据）按第 1 页计；非页结构文档为 0
            return page == 0 ? 0 : page;
        }

        private static String stripNamespace(String qName) {
            int idx = qName.indexOf(':');
            return idx >= 0 ? qName.substring(idx + 1) : qName;
        }
    }
}
