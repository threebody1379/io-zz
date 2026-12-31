package io.zz.agent.harness.controller;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEndEvent;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentResultEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ThinkingBlockDeltaEvent;
import io.agentscope.core.event.ToolCallDeltaEvent;
import io.agentscope.core.event.ToolCallEndEvent;
import io.agentscope.core.event.ToolCallStartEvent;
import io.agentscope.core.event.ToolResultEndEvent;
import io.agentscope.core.event.ToolResultTextDeltaEvent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.UserMessage;
import io.agentscope.harness.agent.HarnessAgent;
import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.entity.AgentUserMsg;
import io.zz.agent.agent.message.AgentMessage;
import io.zz.agent.agent.message.AgentMessageBuilder;
import io.zz.agent.agent.message.data.TextContent;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.agent.agent.service.AgentUserMsgService;
import io.zz.agent.agent.service.AgentUserSessionService;
import io.zz.agent.harness.factory.HarnessAgentLoader;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.support.web.context.IgnoreAuth;
import io.zz.support.web.response.IgnoreResponseWrapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Harness 智能体对话接口（SSE 流式输出）。
 * <p>
 * 与 graph 侧 {@code AgentChatController} 独立：直接消费 AgentScope 2.0 的
 * {@code Flux<AgentEvent>} 细粒度事件流，映射为统一的 {@link AgentMessage} 结构下发。
 * <p>
 * 事件映射：
 * <ul>
 *   <li>{@link TextBlockDeltaEvent} / {@link ThinkingBlockDeltaEvent} → {@code delta}（文本攒批）</li>
 *   <li>{@link ToolCallStartEvent} + {@link ToolCallDeltaEvent} → {@code tool_call}（参数聚合后于 END 事件下发）</li>
 *   <li>{@link ToolResultTextDeltaEvent} → {@code tool_result}（结果聚合后于 END 事件下发）</li>
 *   <li>{@link AgentEndEvent} → {@code done}</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/harness/chat")
@RequiredArgsConstructor
public class HarnessChatController {

    /**
     * 文本攒批阈值：累计满该字符数才下发一条 delta，避免逐字推送
     */
    private static final int BATCH_SIZE = 30;

    private final HarnessAgentLoader harnessAgentLoader;
    private final AgentDslService agentDslService;
    private final AgentUserSessionService agentUserSessionService;
    private final AgentUserMsgService agentUserMsgService;

    @IgnoreAuth
    @IgnoreResponseWrapper
    @PostMapping(value = "/stream/debug", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(@RequestBody ChatReq req, ZzAccount account) {
        Zssert.checkStringNotEmpty(req.getAgentCode(), ResultCode.INVALID_PARAMS, "agentCode 不能为空");
        Zssert.checkStringNotEmpty(req.getMessage(), ResultCode.INVALID_PARAMS, "message 不能为空");

        String sessionId = StringUtils.hasText(req.getThreadId())
                ? req.getThreadId()
                : UUID.randomUUID().toString();

        AgentDslService.AgentDslDTO agentDsl = agentDslService.getByCode(req.getAgentCode())
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("Agent不存在"));
        if (agentDsl.getType() != AgentDsl.Type.HARNESS) {
            throw ResultCode.INVALID_PARAMS.toException(
                    "该智能体形态为 {0}，请走 graph 侧对话接口", agentDsl.getType());
        }

        HarnessAgent harnessAgent = harnessAgentLoader.load(req.getAgentCode());

        // 会话：已存在则命中缓存直接返回，不存在时创建（标题取首条消息）。
        // sessionId(threadId) 同时作为 AgentScope RuntimeContext 的会话隔离键。
        AgentUserSessionService.AgentUserSessionDTO session = account == null
                ? null
                : agentUserSessionService.getOrCreate(AgentUserSessionService.GetOrCreateReq.builder()
                .agentId(agentDsl.getId())
                .accountId(account.getAccountId())
                .threadId(sessionId)
                .title(req.getMessage())
                .operator(account.toOperator())
                .build());

        RuntimeContext context = RuntimeContext.builder()
                .sessionId(sessionId)
                .userId(account != null ? String.valueOf(account.getAccountId()) : "anonymous")
                .build();

        AgentMessageBuilder messageBuilder = AgentMessageBuilder.of(sessionId, agentDsl.getType(),
                agentDsl.getCode(), agentDsl.getCode());

        // 旁路采集器：助手文本 / 工具调用 / 工具结果在流中攒着，对话结束后统一落库
        HarnessMessageRecorder recorder = HarnessMessageRecorder.of(sessionId, agentDsl.getCode(), agentDsl.getType());

        // 流式状态：文本攒批缓冲 + 工具调用/结果按 id 聚合
        StringBuilder textBuffer = new StringBuilder();
        Map<String, ToolCallAccumulator> toolCallAcc = new HashMap<>();
        Map<String, ToolResultAccumulator> toolResultAcc = new HashMap<>();
        List<ServerSentEvent<String>> pending = new ArrayList<>();

        return harnessAgent.streamEvents(List.of(new UserMessage(req.getMessage())), context)
                .concatMap(event -> {
                    pending.clear();
                    mapEvent(event, messageBuilder, recorder, textBuffer, toolCallAcc, toolResultAcc, pending);
                    return Flux.fromIterable(pending);
                })
                .onErrorResume(e -> {
                    log.error("harness chat stream failed, agentCode={}, sessionId={}",
                            req.getAgentCode(), sessionId, e);
                    return Flux.just(sse(messageBuilder.error(
                            StringUtils.hasText(e.getMessage()) ? e.getMessage() : e.getClass().getSimpleName())));
                })
                // 收尾：补发不足 BATCH_SIZE 的文本尾部
                .concatWith(Flux.defer(() -> {
                    List<ServerSentEvent<String>> tail = new ArrayList<>();
                    if (textBuffer.length() > 0) {
                        tail.add(sse(messageBuilder.delta(textBuffer.toString())));
                        textBuffer.setLength(0);
                    }
                    return Flux.fromIterable(tail);
                }))
                // 对话结束后统一落库（用户消息 + 工具调用 + 工具结果 + 助手回复），切到 boundedElastic 执行。
                // append 内部已兜底，失败只告警不影响对话；落库完成后再下发 done。
                .concatWith(Mono.fromRunnable(() -> {
                            if (session != null) {
                                List<AgentUserMsg> msgs = new ArrayList<>();
                                msgs.add(userMsg(session.getId(), sessionId, agentDsl.getType(), agentDsl.getCode(), req));
                                msgs.addAll(recorder.toMsgs(session.getId()));
                                agentUserMsgService.append(AgentUserMsgService.AppendReq.builder()
                                        .operator(account.toOperator())
                                        .msgs(msgs)
                                        .build());
                            }
                        })
                        .subscribeOn(Schedulers.boundedElastic())
                        .onErrorResume(e -> {
                            log.warn("record harness user msg failed, threadId={}", sessionId, e);
                            return Mono.empty();
                        })
                        .thenMany(Flux.just(sse(messageBuilder.done()))));
    }

    // ==================== 落库辅助 ====================

    private static AgentUserMsg userMsg(Long sessionId, String threadId, AgentDsl.Type agentType,
                                        String agentCode, ChatReq req) {
        return AgentUserMsg.builder()
                .sessionId(sessionId)
                .role("user")
                .threadId(threadId)
                .agentCode(agentCode)
                .agentType(agentType)
                .msgs(List.of(AgentMessage.Msg.builder()
                        .type(AgentMessage.Type.user)
                        .mimeType("text/plain")
                        .content(new TextContent(req.getMessage()))
                        .build()))
                .build();
    }

    // ==================== 事件 → SSE 映射 ====================

    private void mapEvent(AgentEvent event, AgentMessageBuilder builder, HarnessMessageRecorder recorder,
                          StringBuilder textBuffer,
                          Map<String, ToolCallAccumulator> toolCallAcc,
                          Map<String, ToolResultAccumulator> toolResultAcc,
                          List<ServerSentEvent<String>> out) {
        if (event instanceof TextBlockDeltaEvent e) {
            appendText(out, textBuffer, builder, e.getDelta());
            recorder.appendText(e.getDelta());
        } else if (event instanceof ThinkingBlockDeltaEvent e) {
            // 推理内容暂按文本 delta 下发（后续可扩展为独立类型）
            appendText(out, textBuffer, builder, e.getDelta());
            recorder.appendText(e.getDelta());
        } else if (event instanceof ToolCallStartEvent e) {
            toolCallAcc.put(e.getToolCallId(), new ToolCallAccumulator(e.getToolCallId(), e.getToolCallName()));
        } else if (event instanceof ToolCallDeltaEvent e) {
            ToolCallAccumulator acc = toolCallAcc.computeIfAbsent(e.getToolCallId(),
                    id -> new ToolCallAccumulator(id, e.getToolCallName()));
            acc.append(e.getDelta());
        } else if (event instanceof ToolCallEndEvent e) {
            ToolCallAccumulator acc = toolCallAcc.remove(e.getToolCallId());
            String name = acc != null ? acc.name : e.getToolCallName();
            String args = acc != null ? acc.arguments() : "";
            out.add(sse(builder.toolCall(e.getToolCallId(), name, args)));
            recorder.addToolCall(e.getToolCallId(), name, args);
        } else if (event instanceof ToolResultTextDeltaEvent e) {
            ToolResultAccumulator acc = toolResultAcc.computeIfAbsent(e.getToolCallId(),
                    id -> new ToolResultAccumulator(id, e.getToolCallName()));
            acc.append(e.getDelta());
        } else if (event instanceof ToolResultEndEvent e) {
            ToolResultAccumulator acc = toolResultAcc.remove(e.getToolCallId());
            String name = acc != null ? acc.name : e.getToolCallName();
            String result = acc != null ? acc.result() : "";
            out.add(sse(builder.toolResult(e.getToolCallId(), name, result)));
            recorder.addToolResult(e.getToolCallId(), name, result);
        } else if (event instanceof AgentResultEvent e) {
            // 最终结果消息：有文本则补发（流中增量已覆盖时通常为空）
            Msg result = e.getResult();
            if (result != null && StringUtils.hasText(result.getTextContent())) {
                appendText(out, textBuffer, builder, result.getTextContent());
                recorder.appendText(result.getTextContent());
            }
        } else if (event instanceof AgentEndEvent) {
            // AgentEnd 不直接发 done，由 concatWith 收尾统一补发，保证尾部文本先于 done
        }
        // 其余事件（MODEL_CALL_START/END、AGENT_START 等）暂不透出
    }

    private void appendText(List<ServerSentEvent<String>> out, StringBuilder buffer,
                            AgentMessageBuilder builder, String text) {
        if (!StringUtils.hasText(text)) {
            return;
        }
        buffer.append(text);
        while (buffer.length() >= BATCH_SIZE) {
            String chunk = buffer.substring(0, BATCH_SIZE);
            buffer.delete(0, BATCH_SIZE);
            out.add(sse(builder.delta(chunk)));
        }
    }

    private static ServerSentEvent<String> sse(AgentMessage message) {
        return ServerSentEvent.<String>builder()
                .data(JsonUtil.toJsonString(message))
                .build();
    }

    // ==================== 聚合器 ====================

    private static final class ToolCallAccumulator {
        final String name;
        private final StringBuilder args = new StringBuilder();

        ToolCallAccumulator(String id, String name) {
            this.name = name;
        }

        void append(String delta) {
            if (delta != null) {
                args.append(delta);
            }
        }

        String arguments() {
            return args.toString();
        }
    }

    private static final class ToolResultAccumulator {
        final String name;
        private final StringBuilder result = new StringBuilder();

        ToolResultAccumulator(String id, String name) {
            this.name = name;
        }

        void append(String delta) {
            if (delta != null) {
                result.append(delta);
            }
        }

        String result() {
            return result.toString();
        }
    }

    @Data
    public static class ChatReq {
        private String threadId;
        private String message;
        private String agentCode;
    }
}
