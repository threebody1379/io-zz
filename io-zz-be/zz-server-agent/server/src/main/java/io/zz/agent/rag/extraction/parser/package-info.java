/**
 * 文档解析 SPI：把原始文件字节抽取为 {@link io.zz.agent.rag.extraction.model.ParseResult}
 * （纯文本 + 标题 / 段落 / 表格等结构化块）。
 * <p>
 * 内置实现：
 * <ul>
 *   <li>{@code TikaDocumentParser}：基于 Apache Tika AutoDetectParser，本地、无外部依赖，默认启用；</li>
 *   <li>{@code DoclingDocumentParser}：基于 docling-serve 远端服务，始终注册；其远端地址 / apiKey /
 *       OCR 等参数随文档的 {@link io.zz.agent.rag.extraction.model.ParseConfig} 传入，
 *       仅当某篇文档选择 DOCLING 解析器时才会发起远端调用。</li>
 * </ul>
 * 新增解析器实现该接口并注册为 Spring Bean 即可，由 {@code ExtractionService} 按
 * {@link io.zz.agent.rag.extraction.model.ParserType} 选择。
 */
package io.zz.agent.rag.extraction.parser;
