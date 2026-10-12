/**
 * 文档分片策略：
 * <ul>
 *   <li>{@code TokenTextChunker}：固定 Token 滑窗（jtokkit CL100K_BASE），带 Token 重叠。
 *       适合无结构爬虫文本 / 日志，缺点是可能切断段落与章节；</li>
 *   <li>{@code RecursiveCharacterTextChunker}：多层分隔符递归切割
 *       （段落 → 行 → 中英文句读 → 空格 → 字符），尽量在高层分隔符处成块，片间带重叠。
 *       企业 PDF / Word / Markdown 通用知识库的推荐策略，前提是解析阶段保留换行与标题；</li>
 *   <li>{@code SentenceTextChunker}：按中英文完整句子切分后聚合到目标长度，句子不被切断，
 *       适合 FAQ / 客服问答 / 短句政策，块大小可能不均衡；</li>
 *   <li>{@code StructuredTikaChunker}：按解析器输出的标题层级 / 页边界 / 表格标签切分，
 *       每个块携带标题路径与页码溯源，表格独立成块，适合带表格、需页码溯源的合同手册，
 *       依赖文档格式规范（标题与表格能被解析器识别）。</li>
 * </ul>
 * 新增分片策略实现 {@code TextChunker} 并注册为 Spring Bean 即可。
 */
package io.zz.agent.rag.extraction.splitter;
