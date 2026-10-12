package io.zz.agent.rag.extraction.parser.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文档解析参数：随文档持久化，解析时直接传入，无全局默认兜底。
 * <p>
 * 解析器类型 {@link ParserType} 是 {@code KnowledgeDocument} 的独立字段，不在本配置内；
 * 本配置仅承载解析器对应的参数（如 Docling 的 baseUrl / apiKey / OCR / 超时）。
 * 所选解析器要求的字段缺失或非法（如选择 DOCLING 但未填 baseUrl）时，解析直接失败。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ParseConfig {

    /** Docling 远端地址，{@link ParserType#DOCLING} 时必填 */
    private String doclingBaseUrl;

    /** Docling Bearer Token，可为空 */
    private String doclingApiKey;

    /** 是否开启 OCR（扫描件 / 图片页） */
    private Boolean ocr;

    /** Docling 连接超时（秒） */
    private Integer connectTimeoutSeconds;

    /** Docling 读取超时（秒），版面解析较慢，默认给足 5 分钟 */
    private Integer readTimeoutSeconds;

    public static ParseConfig docling(String baseUrl) {
        return ParseConfig.builder().doclingBaseUrl(baseUrl).build();
    }
}
