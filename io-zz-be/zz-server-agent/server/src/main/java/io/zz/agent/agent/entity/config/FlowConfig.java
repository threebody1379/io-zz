package io.zz.agent.agent.entity.config;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * FLOW（工作流）配置：按用户输入选择分支执行，未命中任何分支时走默认分支。
 * <p>
 * 分支判定支持多种 {@link MatcherType}（关键字 / 表达式 / LLM 语义），同一工作流内各分支可混用。
 * 命中规则：按 {@link Branch} 配置顺序逐个判定，命中第一个匹配的分支后只执行该分支的智能体；
 * 全部未命中时执行 {@link #defaultAgentCode}（为空则直接结束）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FlowConfig implements IAgentConfig {

    /**
     * 条件分支列表（顺序即判定优先级）
     */
    List<Branch> branches;

    /**
     * 默认分支的智能体编码，为空时未命中任何分支则直接结束
     */
    String defaultAgentCode;

    /**
     * LLM 语义分支所需的模型凭证 Code（任一分支使用 {@link MatcherType#LLM} 时必填）
     */
    String credentialCode;

    /**
     * LLM 语义分支所需的模型 Code（为空时由 {@code credentialCode} 下取默认模型）
     */
    String modelCode;

    /**
     * 追加到 LLM 路由提示词之后的路由指令（叠加在内置分支清单之上）
     */
    String instruction;

    /**
     * 分支匹配器类型：决定该分支用何种方式判定命中。
     */
    @AllArgsConstructor
    public enum MatcherType {
        /**
         * 关键字匹配：输入（忽略大小写）包含任一 {@link Branch#keywords} 即命中
         */
        KEYWORD,
        /**
         * 表达式匹配：用 Spring EL 求值 {@link Branch#expression}，结果为 true 即命中；表达式中可用变量 {@code input}（本次输入文本）
         */
        EXPRESSION,
        /**
         * LLM 语义匹配：由大模型在 {@link #credentialCode}/{@link #modelCode} 指定的模型下，
         * 依据各 LLM 分支的 {@link Branch#capability} 选出最匹配的一个分支
         */
        LLM,
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Branch {

        /**
         * 分支智能体编码（同时作为路由键）
         */
        String agentCode;

        /**
         * 分支匹配器类型，默认 {@link MatcherType#KEYWORD}（保持历史配置兼容）
         */
        MatcherType matcher;

        /**
         * 命中关键字（{@link MatcherType#KEYWORD} 使用，忽略大小写，任一命中即视为命中该分支）
         */
        List<String> keywords;

        /**
         * 匹配表达式（{@link MatcherType#EXPRESSION} 使用），Spring EL，可用变量 {@code input}
         */
        String expression;

        /**
         * 能力描述（{@link MatcherType#LLM} 使用），向路由模型说明该分支适合处理的场景；为空则使用子智能体自身 description
         */
        String capability;

        /**
         * 子分支（嵌套条件）：非空时本分支作为路由容器——命中本分支匹配器后，继续在其子分支中按各自匹配器二次分流。
         * 容器可同时配置 {@link #agentCode} 作为"子分支均未命中"时的兜底智能体；容器本身不占用路由键。
         */
        List<Branch> children;
    }
}
