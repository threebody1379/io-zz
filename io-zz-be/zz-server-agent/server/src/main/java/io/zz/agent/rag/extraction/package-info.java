/**
 * 文档解析与分片。
 *
 * <h2>parse 解析</h2>
 * 支持 Apache Tika（本地，默认）与 Docling（docling-serve 远端版面理解）。
 * 解析器类型 {@code ParserType} 与分片策略 {@code ChunkStrategy} 为 {@code KnowledgeDocument} 的独立字段；
 * Docling 的 base-url / apiKey / OCR 等参数由文档的 {@code ParseConfig} 传入，
 * 统一输出纯文本 + 标题/段落/表格结构化块，见 {@code parser} 包。
 *
 * <h2>splitter 分片</h2>
 * <pre>
 * 分片类型                    核心逻辑                         最佳场景                              短板
 * TokenTextChunker            固定 Token 滑动切分，带重叠       无结构爬虫、日志、快速原型             易切断段落、章节
 * RecursiveCharacterTextChunker 多层分隔符递归切割             企业 PDF/Word/Markdown、通用知识库(推荐) 文档预处理不能清除换行标题
 * SentenceTextChunker         NLP 完整句子聚合                  FAQ、客服问答、短句政策                块大小不均衡
 * StructuredTikaChunker       按标题 / 页面 / 表格标签切割      带表格、页码溯源的合同手册             依赖规范文档格式
 * </pre>
 *
 * <h2>对外提供服务</h2>
 * 由 {@code ExtractionService} 统一提供：
 * <ol>
 *   <li>给出文本，直接按照传入的策略分片；</li>
 *   <li>给出文件地址，通过 ossApi 下载，对文件流解析并按策略分片；</li>
 *   <li>给出文件流，直接解析并按策略分片。</li>
 * </ol>
 * 解析 / 分片参数由调用方显式传入（{@code ParserType} + {@code ParseConfig} /
 * {@code ChunkStrategy} + {@code ChunkConfig}），
 * 无全局默认配置，配置缺失或非法时直接解析失败。
 */
package io.zz.agent.rag.extraction;
