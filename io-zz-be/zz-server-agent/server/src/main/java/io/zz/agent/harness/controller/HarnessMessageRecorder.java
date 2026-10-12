package io.zz.agent.harness.controller;

import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.entity.AgentUserMsg;
import io.zz.agent.agent.message.AgentMessage;
import io.zz.agent.agent.message.data.TextContent;
import io.zz.agent.agent.message.data.ToolContent;

import java.util.ArrayList;
import java.util.List;

/**
 * Harness 对话消息采集器：在 SSE 事件流中旁路收集助手文本 / 工具调用 / 工具结果，
 * 流结束后一次性转成与 {@link AgentMessage} 同构的待落库 {@link AgentUserMsg}。
 * <p>
 * 与 graph 侧 {@code AgentChatMessageHelper.Recorder} 职责一致，但采集源是 AgentScope
 * 的 {@code AgentEvent} 而非 Spring AI {@code Message}，故独立实现、不依赖 graph 包。
 * <p>
 * 当前阶段 harness 无子 Agent（subagents 默认关闭），所有产出归属同一个 agentCode，
 * 不做 outputKey 分组。
 */
final class HarnessMessageRecorder {

    private final String threadId;
    private final String agentCode;
    private final AgentDsl.Type agentType;

    private final StringBuilder assistantText = new StringBuilder();
    private final List<ToolCallRow> toolCalls = new ArrayList<>();
    private final List<ToolResultRow> toolResults = new ArrayList<>();

    private HarnessMessageRecorder(String threadId, String agentCode, AgentDsl.Type agentType) {
        this.threadId = threadId;
        this.agentCode = agentCode;
        this.agentType = agentType;
    }

    static HarnessMessageRecorder of(String threadId, String agentCode, AgentDsl.Type agentType) {
        return new HarnessMessageRecorder(threadId, agentCode, agentType);
    }

    void appendText(String text) {
        if (text != null) {
            assistantText.append(text);
        }
    }

    void addToolCall(String id, String name, String arguments) {
        toolCalls.add(new ToolCallRow(id, name, arguments));
    }

    void addToolResult(String id, String name, String result) {
        toolResults.add(new ToolResultRow(id, name, result));
    }

    /**
     * 转成待落库消息：工具调用 → 工具结果 → 助手总结，顺序即对话顺序。
     */
    List<AgentUserMsg> toMsgs(Long sessionId) {
        List<AgentUserMsg> msgs = new ArrayList<>();
        for (ToolCallRow tc : toolCalls) {
            msgs.add(row(sessionId, "assistant", List.of(AgentMessage.Msg.builder()
                    .type(AgentMessage.Type.tool_call)
                    .mimeType("application/json")
                    .content(ToolContent.builder().id(tc.id()).name(tc.name()).arguments(tc.arguments()).build())
                    .build())));
        }
        for (ToolResultRow tr : toolResults) {
            msgs.add(row(sessionId, "tool", List.of(AgentMessage.Msg.builder()
                    .type(AgentMessage.Type.tool_result)
                    .mimeType("text/plain")
                    .content(ToolContent.builder().id(tr.id()).name(tr.name()).result(tr.result()).build())
                    .build())));
        }
        if (assistantText.length() > 0) {
            msgs.add(row(sessionId, "assistant", List.of(AgentMessage.Msg.builder()
                    .type(AgentMessage.Type.delta)
                    .mimeType("text/plain")
                    .content(new TextContent(assistantText.toString()))
                    .build())));
        }
        return msgs;
    }

    private AgentUserMsg row(Long sessionId, String role, List<AgentMessage.Msg> segments) {
        return AgentUserMsg.builder()
                .sessionId(sessionId)
                .role(role)
                .threadId(threadId)
                .agentCode(agentCode)
                .agentType(agentType)
                .outputKey(agentCode)
                .finalOutputKey(agentCode)
                .msgs(segments)
                .build();
    }

    private record ToolCallRow(String id, String name, String arguments) {
    }

    private record ToolResultRow(String id, String name, String result) {
    }
}
