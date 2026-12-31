package io.zz.agent.graph.controller;

import com.alibaba.cloud.ai.graph.NodeOutput;
import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.agent.Agent;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import com.alibaba.cloud.ai.graph.streaming.OutputType;
import com.alibaba.cloud.ai.graph.streaming.StreamingOutput;
import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.entity.AgentUserMsg;
import io.zz.agent.graph.factory.AgentFactory;
import io.zz.agent.graph.factory.DefaultAgentLoader;
import io.zz.agent.graph.factory.impl.hook.RAGAgentHook;
import io.zz.agent.agent.message.AgentMessage;
import io.zz.agent.agent.message.AgentMessageBuilder;
import io.zz.agent.agent.message.data.MediaContent;
import io.zz.agent.agent.message.data.MediaContent.MediaItem;
import io.zz.agent.agent.message.data.ReferenceContent;
import io.zz.agent.agent.message.data.TextContent;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.agent.agent.service.AgentUserMsgService;
import io.zz.agent.agent.service.AgentUserSessionService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.support.web.context.IgnoreAuth;
import io.zz.support.web.response.IgnoreResponseWrapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 智能体对话接口（SSE 流式输出，debug 用）。
 * <p>
 * 统一返回 {@link AgentMessage}：SSE 每帧的 data 均为 {@link AgentMessage} JSON，
 * 由其中的 {@code msgs[].type}（delta / tool_call / tool_result / rag_reference / error / done）区分语义，
 * 执行异常同样以 {@code error} 类型的 {@link AgentMessage} 下发，不再使用具名 event。
 * <p>
 * 对话消息会旁路写入 {@code agent_user_msg}（不参与模型上下文），用于恢复聊天记录。
 */
@Slf4j
@RestController
@RequestMapping("/agent/chat")
@RequiredArgsConstructor
public class AgentChatController {

    /**
     * 文本攒批阈值：累计满该字符数才下发一条 delta，避免逐字推送
     */
    private static final int BATCH_SIZE = 30;

    /**
     * 子 Agent 以子图方式运行，框架会把 {@code _AGENT_} 元数据置为 {@code subgraph_<agentName>}；
     * 去掉该前缀即还原为子 Agent 自身的 code，可用作其输出键
     */
    private static final String SUBGRAPH_PREFIX = "subgraph_";

    private final DefaultAgentLoader defaultAgentLoader;
    private final AgentDslService agentDslService;
    private final AgentUserSessionService agentUserSessionService;
    private final AgentUserMsgService agentUserMsgService;

    @IgnoreAuth
    @IgnoreResponseWrapper
    @PostMapping(value = "/stream/debug", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(@RequestBody ChatReq req, ZzAccount account) {
        Zssert.checkStringNotEmpty(req.getAgentCode(), ResultCode.INVALID_PARAMS, "agentCode 不能为空");
        Zssert.check(StringUtils.hasText(req.getMessage()) || !CollectionUtils.isEmpty(req.getMedia()),
                ResultCode.INVALID_PARAMS, "message 与 media 不能同时为空");

        // 未传会话 id 时用临时 thread，避免 checkpoint saver 因 threadId 为空报错
        String threadId = StringUtils.hasText(req.getThreadId())
                ? req.getThreadId()
                : UUID.randomUUID().toString();
        AgentDslService.AgentDslDTO agentDsl = agentDslService.getByCode(req.getAgentCode())
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("Agent不存在"));
        AgentFactory.AgentDTO agentDTO = defaultAgentLoader.loadAgentDTO(req.getAgentCode());
        Agent agent = agentDTO.getAgent();

        // 会话：已存在则命中缓存直接返回，不存在时创建（标题取首条消息，截取在 AgentUserSessionServiceImpl 内完成）
        AgentUserSessionService.AgentUserSessionDTO session = account == null
                ? null
                : agentUserSessionService.getOrCreate(AgentUserSessionService.GetOrCreateReq.builder()
                .agentId(agentDsl.getId())
                .accountId(account.getAccountId())
                .threadId(threadId)
                .title(req.getMessage())
                .operator(account.toOperator())
                .build());
        // 旁路采集器：用户消息 / 助手增量文本 / 助手多模态 / 工具结果都在流中攒着，对话结束后统一落库
        AgentMessageBuilder messageBuilder = AgentMessageBuilder.of(threadId,
                agentDsl.getType(),
                agentDTO.getAgentCode(),
                agentDTO.getFinalOutputKey());
        AgentChatMessageHelper.Recorder recorder = AgentChatMessageHelper.recorder(threadId,
                agentDTO.getAgentCode(),
                agentDsl.getType(),
                agentDTO.getFinalOutputKey());

        // 流式分片会对同一个 toolCall 反复下发（后续分片 name 可能为空），这里按 id 只保留首次
        Set<String> emittedToolCalls = new LinkedHashSet<>();
        // 文本攒够 BATCH_SIZE 个字符再一次性下发，避免逐字推送
        StringBuilder textBuffer = new StringBuilder();
        // 最近一次产出节点的输出键（NodeOutput.node()），供流末尾补发缓冲尾部使用
        String[] lastOutputKey = {null};
        // RAG 引用收集队列（请求作用域）：RAGAgentHook 命中后经 RunnableConfig metadata 写入，
        // 随节点输出逐批取出下发；hook 可能在图执行的任意阶段（如顺序流后段子 Agent）才写入，
        // 故每个输出都尝试取一轮，而不是只取首次
        Queue<List<ReferenceContent.RagReference>> pendingReferences = new ConcurrentLinkedQueue<>();

        return Flux.defer(() -> {
                    Flux<NodeOutput> outputFlux;
                    try {
                        outputFlux = agent.stream(
                                AgentChatMessageHelper.toUserMessages(req.getMessage(), req.getMedia()),
                                RunnableConfig.builder()
                                        .threadId(threadId)
                                        .addMetadata(RAGAgentHook.RAG_REFERENCE_SINK_KEY,
                                                (RAGAgentHook.RagReferenceSink) pendingReferences::add)
                                        .build());
                    } catch (GraphRunnerException e) {
                        return Flux.<ServerSentEvent<String>>error(e);
                    }
                    return outputFlux.concatMap(output -> {
                        // 先于答案下发本批引用
                        Flux<ServerSentEvent<String>> references = referenceEvents(pendingReferences,
                                agentDTO.getFinalOutputKey(), messageBuilder, recorder);
                        // 旁路采集：仅 StreamingOutput 携带可落库的消息
                        if (output instanceof StreamingOutput<?> so && so.message() != null) {
                            recorder.accept(so.message(), outputKeyOf(output), resolveOutputType(output));
                            // 记录最近一次产出的输出键，供缓冲尾部补齐
                            lastOutputKey[0] = outputKeyOf(output);
                        }
                        return Flux.concat(references, toEvents(output, emittedToolCalls, textBuffer, messageBuilder));
                    });
                })
                .onErrorResume(e -> {
                    log.error("agent chat stream failed, agentCode={}, sessionId={}", req.getAgentCode(), threadId, e);
                    return Flux.just(event(messageBuilder.error(StringUtils.hasText(e.getMessage())
                            ? e.getMessage()
                            : e.getClass().getSimpleName())));
                })
                // 收尾：末尾 hook 写入但未遇输出的引用兜底下发，再补发不足 BATCH_SIZE 的文本尾部
                .concatWith(Flux.defer(() -> Flux.concat(
                        referenceEvents(pendingReferences, agentDTO.getFinalOutputKey(), messageBuilder, recorder),
                        flushRemaining(textBuffer, messageBuilder.withOutputKey(lastOutputKey[0])))))
                // 对话结束后统一落库（用户消息 + 工具结果 + 助手回复），切到 boundedElastic 执行
                // append 内部已兜底，失败不影响对话
                .concatWith(Mono.fromRunnable(() -> {
                            if (session != null) {
                                List<AgentUserMsg> msgs = new ArrayList<>();
                                msgs.add(userMsg(session.getId(), threadId, agentDsl.getType(), agentDTO.getAgentCode(), req));
                                msgs.addAll(recorder.toMsgs(session.getId()));
                                agentUserMsgService.append(AgentUserMsgService.AppendReq.builder()
                                        .operator(account.toOperator())
                                        .msgs(msgs)
                                        .build());
                            }
                        })
                        .subscribeOn(Schedulers.boundedElastic())
                        // 兜底：append 不抛异常，这里仅保证 DONE 一定能下发
                        .onErrorResume(e -> {
                            log.warn("record agent user msg failed, threadId={}", threadId, e);
                            return Mono.empty();
                        })
                        .thenMany(Flux.just(event(messageBuilder.done()))));
    }

    /**
     * 取当前 {@link NodeOutput} 的输出键：优先用它产出的 agent（去掉子图前缀还原为 agent code），
     * 缺失时退回节点名。这样每个子 Agent 的输出都能被隔离，前端据此与 finalOutputKey 比对。
     */
    private static String outputKeyOf(NodeOutput output) {
        String agent = output.agent();
        if (StringUtils.hasText(agent)) {
            return agent.startsWith(SUBGRAPH_PREFIX) ? agent.substring(SUBGRAPH_PREFIX.length()) : agent;
        }
        return output.node();
    }

    /**
     * 还原 {@link NodeOutput} 的真实语义类型。
     * <p>
     * 子 Agent（LOOP / SEQUENTIAL / PARALLEL / FLOW / LLM_ROUTING / SUPERVISOR 等）是以
     * 内联子图方式运行的，编译期会把子图节点 id 改写成 {@code "<子Agent名>-<原节点id>"}
     * （{@code SubGraphNode.PREFIX_FORMAT}），导致框架按 id 前缀算出的 {@link OutputType}
     * 从 {@code AGENT_MODEL_*} / {@code AGENT_TOOL_*} 退化成 {@code GRAPH_NODE_*}，
     * 进而 SSE 侧不识别增量文本与工具结果、落库还把聚合全文当新内容重复拼入。
     * 这里剥掉子图前缀、用真实节点 id 重新判定语义。
     */
    private static OutputType resolveOutputType(NodeOutput output) {
        if (!(output instanceof StreamingOutput<?> so) || so.getOutputType() == null) {
            return null;
        }
        String node = output.node();
        String realNode = StringUtils.hasText(node) ? stripSubGraphPrefix(node) : null;
        if (!StringUtils.hasText(realNode)) {
            return so.getOutputType();
        }
        boolean streaming = so.getOutputType().name().endsWith("_STREAMING");
        return OutputType.from(streaming, realNode);
    }

    /**
     * 子图内联后节点 id 形如 {@code "parent-child-_AGENT_MODEL_"}，取最后一个 {@code '-'}
     * 之后的真实节点名（{@code _AGENT_MODEL_} / {@code _AGENT_TOOL_} / ...）
     */
    private static String stripSubGraphPrefix(String nodeId) {
        int idx = nodeId.lastIndexOf('-');
        return idx >= 0 && idx < nodeId.length() - 1 ? nodeId.substring(idx + 1) : nodeId;
    }

    /**
     * 把框架透出的 {@link NodeOutput} 转成 SSE 事件：data 统一为 {@link AgentMessage} JSON，
     * 语义由 {@code msgs[].type} 区分（delta / tool_call / tool_result）。
     * <p>
     * 额外信息（图节点 / 产出 worker 等）来自 {@link NodeOutput}；文本增量按 {@link #BATCH_SIZE}
     * 个字符攒批后一次性下发，不再逐字推送。
     */
    private Flux<ServerSentEvent<String>> toEvents(NodeOutput output, Set<String> emittedToolCalls,
                                                   StringBuilder textBuffer, AgentMessageBuilder messageBuilder) {
        if (!(output instanceof StreamingOutput<?> so) || so.message() == null) {
            return Flux.empty();
        }
        OutputType type = resolveOutputType(output);
        Message message = so.message();
        // 绑定当前 NodeOutput 的输出键，使本段消息归属到实际产出的 agent
        AgentMessageBuilder nodeBuilder = messageBuilder.withOutputKey(outputKeyOf(output));

        List<ServerSentEvent<String>> events = new ArrayList<>();
        if (message instanceof AssistantMessage assistant) {
            events.addAll(toolCallEvents(assistant, emittedToolCalls, nodeBuilder));
            // 仅流式增量文本参与攒批，终态（FINISHED）携带累计全文，跳过避免重复
            if (type == OutputType.AGENT_MODEL_STREAMING && StringUtils.hasText(assistant.getText())) {
                appendToBuffer(events, textBuffer, assistant.getText(), nodeBuilder);
            }
        } else if (message instanceof ToolResponseMessage toolResponse
                && type == OutputType.AGENT_TOOL_FINISHED) {
            toolResponse.getResponses().forEach(r -> events.add(toolResultEvent(r, nodeBuilder)));
        }
        return Flux.fromIterable(events);
    }

    /**
     * 把文本追加进缓冲，每攒满 {@link #BATCH_SIZE} 个字符就产出一条 delta 事件
     */
    private void appendToBuffer(List<ServerSentEvent<String>> events, StringBuilder buffer, String text,
                                AgentMessageBuilder messageBuilder) {
        buffer.append(text);
        while (buffer.length() >= BATCH_SIZE) {
            String chunk = buffer.substring(0, BATCH_SIZE);
            buffer.delete(0, BATCH_SIZE);
            events.add(event(messageBuilder.delta(chunk)));
        }
    }

    /**
     * 流结束补发缓冲尾部（不足 {@link #BATCH_SIZE} 的剩余文本）
     */
    private Flux<ServerSentEvent<String>> flushRemaining(StringBuilder buffer, AgentMessageBuilder messageBuilder) {
        if (buffer.length() == 0) {
            return Flux.empty();
        }
        String text = buffer.toString();
        buffer.setLength(0);
        return Flux.just(event(messageBuilder.delta(text)));
    }

    private ServerSentEvent<String> toolResultEvent(ToolResponseMessage.ToolResponse r, AgentMessageBuilder messageBuilder) {
        return event(messageBuilder.toolResult(r.id(), r.name(), r.responseData()));
    }

    /**
     * 取出并下发当前已就绪的知识库引用：先回填给旁路采集器落库，再作为一条 {@code rag_reference} 事件下发。
     * <p>
     * 引用由 {@code RAGAgentHook} 写入请求级收集队列（{@link RAGAgentHook#RAG_REFERENCE_SINK_KEY}），
     * 取出即消费；多个 RAG 子 Agent 分批写入时逐批下发。
     */
    private Flux<ServerSentEvent<String>> referenceEvents(Queue<List<ReferenceContent.RagReference>> pending,
                                                         String finalOutputKey,
                                                         AgentMessageBuilder messageBuilder,
                                                         AgentChatMessageHelper.Recorder recorder) {
        List<ReferenceContent.RagReference> references = new ArrayList<>();
        for (List<ReferenceContent.RagReference> batch; (batch = pending.poll()) != null; ) {
            references.addAll(batch);
        }
        if (references.isEmpty()) {
            return Flux.empty();
        }
        recorder.references(references);
        AgentMessage am = messageBuilder.withOutputKey(finalOutputKey).reference(references);
        return am == null ? Flux.empty() : Flux.just(event(am));
    }

    private List<ServerSentEvent<String>> toolCallEvents(AssistantMessage message, Set<String> emittedToolCalls,
                                                         AgentMessageBuilder messageBuilder) {
        if (!message.hasToolCalls()) {
            return List.of();
        }
        List<ServerSentEvent<String>> events = new ArrayList<>();
        for (AssistantMessage.ToolCall toolCall : message.getToolCalls()) {
            // id 为空（极少数供应商）时无法去重，直接下发
            if (toolCall.id() != null && !emittedToolCalls.add(toolCall.id())) {
                continue;
            }
            events.add(event(messageBuilder.toolCall(toolCall.id(), toolCall.name(), toolCall.arguments())));
        }
        return events;
    }

    /**
     * 统一以 {@link AgentMessage} JSON 作为 SSE data 下发（不再使用具名 event）
     */
    private ServerSentEvent<String> event(AgentMessage am) {
        return ServerSentEvent.<String>builder()
                .data(JsonUtil.toJsonString(am))
                .build();
    }

    /**
     * 用户输入消息（与 {@link AgentMessage} 同构）：文本与多模态分片都放进 msgs。
     */
    private static AgentUserMsg userMsg(Long sessionId, String threadId, AgentDsl.Type agentType,
                                        String agentCode, ChatReq req) {
        List<AgentMessage.Msg> segments = new ArrayList<>();
        if (StringUtils.hasText(req.getMessage())) {
            segments.add(AgentMessage.Msg.builder()
                    .type(AgentMessage.Type.user)
                    .mimeType("text/plain")
                    .content(new TextContent(req.getMessage()))
                    .build());
        }
        if (!CollectionUtils.isEmpty(req.getMedia())) {
            segments.add(AgentMessage.Msg.builder()
                    .type(AgentMessage.Type.media)
                    .content(MediaContent.builder().media(req.getMedia()).build())
                    .build());
        }
        return AgentUserMsg.builder()
                .sessionId(sessionId)
                .role("user")
                .threadId(threadId)
                .agentCode(agentCode)
                .agentType(agentType)
                .msgs(segments)
                .build();
    }

    /**
     * HTTP 层请求体：agentCode 决定实例化哪个智能体（及其模型 / 技能 / 工具 / 记忆）。
     */
    @Data
    public static class ChatReq {
        private String threadId;
        private String message;
        private String agentCode;
        /**
         * 多模态分片（图片 / 音频 / 视频 / 文件）：只传引用（mimeType + url 或 fileId），
         * 二进制走对象存储，type 由服务端按 mimeType 推导
         */
        private List<MediaItem> media;
    }
}
