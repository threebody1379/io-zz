package io.zz.agent.agent.entity.config;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * LOOP（循环）配置：同一个子智能体按策略反复执行。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoopConfig implements IAgentConfig {

    /**
     * 循环体内执行的子智能体编码（有且仅有一个）
     */
    String subAgentCode;

    /**
     * 循环策略，默认 {@link Mode#COUNT}
     */
    Mode mode;

    /**
     * 循环次数：
     * <ul>
     * <li>{@link Mode#COUNT}：必填，固定循环次数，必须大于 0；</li>
     * <li>{@link Mode#CONDITION}：可选，作为安全兜底的最大循环次数，为空取框架默认 1000；</li>
     * <li>{@link Mode#ARRAY}：忽略，循环次数由数组长度决定。</li>
     * </ul>
     */
    Integer maxCount;

    /**
     * {@link Mode#ARRAY} 时如何从消息中解析待遍历的 JSON 数组；为空时取最后一条消息文本按 JSON 数组解析。
     */
    ArraySource array;

    /**
     * {@link Mode#CONDITION} 时的终止条件：判定为真即退出循环。
     */
    Condition condition;

    public enum Mode {
        /**
         * 固定次数循环，取 maxCount
         */
        COUNT,
        /**
         * 遍历消息中的 JSON 数组，对每个元素执行一次
         */
        ARRAY,
        /**
         * 每轮结束后按 {@link #condition} 判定，满足即退出（do-while 的反向语义：条件为真则停）
         */
        CONDITION,
    }

    /**
     * 从消息列表中的哪条消息取文本。
     */
    public enum MessageSource {
        /**
         * 最后一条消息
         */
        LAST,
        /**
         * 最后一条用户消息
         */
        LAST_USER,
        /**
         * 第一条消息
         */
        FIRST,
    }

    /**
     * 文本匹配方式。
     */
    public enum Match {
        /**
         * 包含
         */
        CONTAINS,
        /**
         * 相等（比较前去除首尾空白）
         */
        EQUALS,
        /**
         * 以指定内容开头（比较前去除首尾空白）
         */
        STARTS_WITH,
        /**
         * 以指定内容结尾（比较前去除首尾空白）
         */
        ENDS_WITH,
        /**
         * 正则匹配（存在命中即视为匹配）
         */
        REGEX,
    }

    /**
     * ARRAY 模式的数组提取配置。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ArraySource {

        /**
         * 取文本的消息来源，默认 {@link MessageSource#LAST}
         */
        MessageSource source;

        /**
         * 数组在文本 JSON 中的字段路径（点号分隔，如 {@code data.items}）；
         * 为空表示文本本身即 JSON 数组。
         */
        String path;
    }

    /**
     * CONDITION 模式的终止条件配置。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Condition {

        /**
         * 取文本的消息来源，默认 {@link MessageSource#LAST}
         */
        MessageSource source;

        /**
         * 匹配方式，默认 {@link Match#CONTAINS}
         */
        Match match;

        /**
         * 匹配内容（REGEX 时为正则表达式）
         */
        String value;

        /**
         * 是否对匹配结果取反，默认 false
         */
        Boolean negate;
    }
}
