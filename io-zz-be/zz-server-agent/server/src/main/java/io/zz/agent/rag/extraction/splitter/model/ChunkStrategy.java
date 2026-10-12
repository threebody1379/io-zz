package io.zz.agent.rag.extraction.splitter.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 分片策略。
 * <p>
 * 各策略取舍见 {@code extraction/package-info.java}：
 * <ul>
 *   <li>{@link #TOKEN}：固定 Token 滑窗 + 重叠，无结构文本 / 快速原型；</li>
 *   <li>{@link #RECURSIVE_CHARACTER}：多层分隔符递归切分，通用知识库默认；</li>
 *   <li>{@link #SENTENCE}：按完整句子聚合，FAQ / 短政策问答；</li>
 *   <li>{@link #STRUCTURED}：按标题 / 页 / 表格结构化切分，合同手册等规范文档。</li>
 * </ul>
 */
@Getter
@AllArgsConstructor
public enum ChunkStrategy {

    /** 固定 Token 滑动切分（CL100K_BASE 编码），片间带 Token 重叠 */
    TOKEN("固定 Token 滑窗切分"),

    /** 多层分隔符递归切分（段落 → 行 → 句 → 字符），尽量保持语义完整 */
    RECURSIVE_CHARACTER("递归字符切分"),

    /** 中英文整句切分后按目标长度聚合，保证句子不被切断 */
    SENTENCE("整句聚合切分"),

    /** 基于解析器输出的标题 / 页 / 表格结构切分，块内携带标题层级与页码溯源 */
    STRUCTURED("结构化标签切分");

    private final String desc;
}
