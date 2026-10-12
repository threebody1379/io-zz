package io.zz.agent.agent.message;

import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.message.data.IMessageContent;
import io.zz.agent.agent.message.data.ReferenceContent;
import io.zz.agent.agent.message.data.TextContent;
import io.zz.agent.agent.message.data.ToolContent;

import java.util.List;

/**
 * {@link AgentMessage} 构建器：固化「归属元信息 + 单段消息体」的组装方式，
 * 让调用方（如 SSE 控制器）只关注内容与类型，不再重复拼装消息结构。
 * <p>
 * 约定：一条 {@link AgentMessage} 由归属上下文（threadId + 智能体形态与编码）与
 * 一段 {@code msgs} 组成，角色由消息类型决定（文本/工具调用为 assistant，工具结果为 tool，
 * 异常为 system）。
 */
public class AgentMessageBuilder {

    private final String threadId;
    private final AgentDsl.Type type;
    private final String agentCode;
    private final String outputKey;
    private final String finalOutputKey;

    private AgentMessageBuilder(String threadId, AgentDsl.Type type, String agentCode, String outputKey, String finalOutputKey) {
        this.threadId = threadId;
        this.type = type;
        this.agentCode = agentCode;
        this.outputKey = outputKey;
        this.finalOutputKey = finalOutputKey;
    }

    /**
     * 以归属上下文创建构建器
     *
     * @param threadId       对话线程 id
     * @param type           智能体形态
     * @param agentCode      顶层智能体编码
     * @param finalOutputKey 最终输出键（可为空）
     */
    public static AgentMessageBuilder of(String threadId, AgentDsl.Type type, String agentCode, String finalOutputKey) {
        return new AgentMessageBuilder(threadId, type, agentCode, null, finalOutputKey);
    }

    /**
     * 派生一个绑定「当前 NodeOutput 输出键」的构建器（其余上下文沿用）
     */
    public AgentMessageBuilder withOutputKey(String outputKey) {
        return new AgentMessageBuilder(threadId, type, agentCode, outputKey, finalOutputKey);
    }

    /**
     * 模型增量文本（{@code delta}）
     */
    public AgentMessage delta(String text) {
        return build("assistant", AgentMessage.Type.delta, "text/plain", new TextContent(text));
    }

    /**
     * 模型发起工具调用（{@code tool_call}）
     */
    public AgentMessage toolCall(String id, String name, String arguments) {
        return build("assistant", AgentMessage.Type.tool_call, "application/json",
                ToolContent.builder().id(id).name(name).arguments(arguments).build());
    }

    /**
     * 工具执行结果（{@code tool_result}）
     */
    public AgentMessage toolResult(String id, String name, String result) {
        return build("tool", AgentMessage.Type.tool_result, "text/plain",
                ToolContent.builder().id(id).name(name).result(result).build());
    }

    /**
     * 执行异常（{@code error}）
     */
    public AgentMessage error(String message) {
        return build("system", AgentMessage.Type.error, "text/plain", new TextContent(message));
    }

    /**
     * 知识库引用（{@code rag_reference}）：本轮回答命中了哪些知识库及其中的哪些文档
     *
     * @param references 引用来源，为空时返回 null（调用方据此跳过下发）
     */
    public AgentMessage reference(List<ReferenceContent.RagReference> references) {
        if (references == null || references.isEmpty()) {
            return null;
        }
        return build("system", AgentMessage.Type.rag_reference, "application/json",
                ReferenceContent.builder().references(references).build());
    }

    /**
     * 结束标记（{@code done}）
     */
    public AgentMessage done() {
        return build("assistant", AgentMessage.Type.done, null, null);
    }

    private AgentMessage build(String role, AgentMessage.Type msgType, String mimeType, IMessageContent content) {
        return AgentMessage.builder()
                .role(role)
                .threadId(threadId)
                .agent(agentMeta())
                .msgs(List.of(AgentMessage.Msg.builder()
                        .type(msgType)
                        .mimeType(mimeType)
                        .content(content)
                        .build()))
                .build();
    }

    private AgentMessage.AgentMeta agentMeta() {
        return AgentMessage.AgentMeta.builder()
                .agentCode(agentCode)
                .type(type)
                .outputKey(outputKey)
                .finalOutputKey(finalOutputKey)
                .build();
    }
}
