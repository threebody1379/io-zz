package io.zz.agent.agent.message;

import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.message.data.IMessageContent;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.util.List;

/**
 * 智能体返回消息的统一结构：后续 agent 的输出（增量文本 / 工具调用 / 工具结果 / 子智能体派发）
 * 均通过该结构承载，前端按 {@link Type} 与 {@link Msg} 渲染即可，无需关心底层框架差异。
 * <p>
 * 建议的 SSE 透出方式：{@code event} 仍用流式粒度（delta / tool_call / tool_result），
 * {@code data} 为该结构的 JSON，便于一条事件同时带全归属元信息与结构化内容。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentMessage {

    /**
     * 消息角色：user / assistant / tool
     */
    private String role;

    /**
     * 对话线程 id（记忆隔离维度，对应 checkpoint saver 的 threadId）
     */
    private String threadId;

    /**
     * 归属智能体元信息
     */
    private AgentMeta agent;

    /**
     * 消息体集合：一条 AgentMessage 可携带多段（如文本增量 + 多模态分片 + 工具调用）
     */
    private List<Msg> msgs;

    /**
     * 单层消息体
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Msg {
        /**
         * 消息体类型
         */
        private Type type;

        /**
         * 内容 MIME（文本为 text/plain，多模态分片按实际类型，工具为 application/json）
         */
        private String mimeType;

        /**
         * 文本内容：delta 增量片段 / tool_result 的结果摘要
         */
        private IMessageContent content;

    }

    /**
     * 智能体元信息：标识本次产出归属哪个智能体、最终输出落在哪个子智能体
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AgentMeta {
        private String agentCode;
        private AgentDsl.Type type;
        /**
         * 当前 NodeOutput 的输出键（产出本段消息的节点键）
         */
        private String outputKey;
        /**
         * 最终输出键（最终结果落在的状态键）
         */
        private String finalOutputKey;

        /**
         * 是否应展示给用户：无 finalOutputKey 时全部展示；有 finalOutputKey 时仅展示
         * 产出键（outputKey）与之一致的 agent 的输出，其余由前端折叠。
         */
        public Boolean isFinalOutput() {
            return StringUtils.isBlank(finalOutputKey) || Strings.CS.equals(outputKey, finalOutputKey);
        }
    }

    /**
     * 消息类型
     */
    public enum Type {
        /**
         * 模型增量文本
         */
        delta,
        /**
         * 模型发起工具调用
         */
        tool_call,
        /**
         * 工具执行结果
         */
        tool_result,
        /**
         * 执行异常
         */
        error,
        /**
         * 结束标记
         */
        done,
        /**
         * 用户输入文本
         */
        user,
        /**
         * 多模态分片（图片 / 音频 / 视频 / 文件）
         */
        media,
        /**
         * 知识库引用：本轮回答召回命中的知识库及其中的文档
         * <p>
         * 由 {@code RAGAgentHook} 检索成功后下发（role 为 system），前端据此展示引用来源，
         * 并随助手消息一同落库。
         */
        rag_reference,
    }
}
