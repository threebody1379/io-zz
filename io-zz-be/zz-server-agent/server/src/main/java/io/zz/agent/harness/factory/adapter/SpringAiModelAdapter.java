package io.zz.agent.harness.factory.adapter;

import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.model.ChatUsage;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.model.ToolSchema;
import io.zz.support.common.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.DefaultToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;

/**
 * Spring AI {@link ChatModel} → AgentScope {@link Model} 桥接适配器。
 *
 * <p>只桥接模型调用，不桥接工具执行：工具定义以只读 {@link ToolCallback} 透传给 Spring AI
 * 并关闭其内部工具执行（{@code internalToolExecutionEnabled=false}），工具调用由
 * AgentScope ReAct 循环自行调度执行。
 *
 * <p>流式语义：向上游透传 Spring AI 的增量 chunk（文本增量放入 {@link TextBlock}，
 * 工具调用参数增量放入 {@link ToolUseBlock#getContent()}），由 AgentScope 侧的
 * {@code TextAccumulator}/{@code ToolCallsAccumulator} 负责聚合。
 */
@Slf4j
public class SpringAiModelAdapter implements Model {

    private final ChatModel chatModel;

    private final String modelName;

    public SpringAiModelAdapter(ChatModel chatModel, String modelName) {
        this.chatModel = chatModel;
        this.modelName = modelName;
    }

    @Override
    public Flux<io.agentscope.core.model.ChatResponse> stream(
            List<Msg> messages, List<ToolSchema> tools, GenerateOptions options) {
        Prompt prompt = buildPrompt(messages, tools, options);
        return chatModel.stream(prompt).map(this::toAgentScopeResponse)
                .filter(resp -> !resp.getContent().isEmpty() || resp.getUsage() != null);
    }

    @Override
    public String getModelName() {
        if (StringUtils.hasText(modelName)) {
            return modelName;
        }
        ChatOptions defaults = chatModel.getDefaultOptions();
        return defaults != null && StringUtils.hasText(defaults.getModel())
                ? defaults.getModel()
                : "unknown";
    }

    // ==================== 请求侧：AgentScope → Spring AI ====================

    private Prompt buildPrompt(List<Msg> messages, List<ToolSchema> tools, GenerateOptions options) {
        List<Message> springMessages = new ArrayList<>();
        if (messages != null) {
            for (Msg msg : messages) {
                springMessages.add(toSpringMessage(msg));
            }
        }
        return new Prompt(springMessages, buildChatOptions(tools, options));
    }

    private Message toSpringMessage(Msg msg) {
        MsgRole role = msg.getRole();
        if (role == MsgRole.SYSTEM) {
            return new SystemMessage(nullToEmpty(msg.getTextContent()));
        }
        if (role == MsgRole.ASSISTANT) {
            AssistantMessage.Builder builder = AssistantMessage.builder()
                    .content(nullToEmpty(msg.getTextContent()));
            List<AssistantMessage.ToolCall> toolCalls = new ArrayList<>();
            for (ToolUseBlock toolUse : msg.getContentBlocks(ToolUseBlock.class)) {
                toolCalls.add(new AssistantMessage.ToolCall(
                        toolUse.getId(),
                        "function",
                        toolUse.getName(),
                        resolveArgumentsJson(toolUse)));
            }
            if (!toolCalls.isEmpty()) {
                builder.toolCalls(toolCalls);
            }
            return builder.build();
        }
        if (role == MsgRole.TOOL) {
            List<ToolResponseMessage.ToolResponse> responses = new ArrayList<>();
            for (ToolResultBlock result : msg.getContentBlocks(ToolResultBlock.class)) {
                responses.add(new ToolResponseMessage.ToolResponse(
                        result.getId(), result.getName(), extractText(result.getOutput())));
            }
            return ToolResponseMessage.builder().responses(responses).build();
        }
        // USER 及未知角色统一按用户消息处理
        return new UserMessage(nullToEmpty(msg.getTextContent()));
    }

    /**
     * 工具入参序列化：优先使用结构化的 {@code input} map；流式中间块可能只有原始 JSON
     * 片段（{@code content}），此时原样透传。
     */
    private String resolveArgumentsJson(ToolUseBlock toolUse) {
        if (!CollectionUtils.isEmpty(toolUse.getInput())) {
            return JsonUtil.toJsonString(toolUse.getInput());
        }
        return StringUtils.hasText(toolUse.getContent()) ? toolUse.getContent() : "{}";
    }

    private String extractText(List<ContentBlock> blocks) {
        if (blocks == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (ContentBlock block : blocks) {
            if (block instanceof TextBlock text) {
                if (!sb.isEmpty()) {
                    sb.append('\n');
                }
                sb.append(nullToEmpty(text.getText()));
            }
        }
        return sb.toString();
    }

    /**
     * 构建 Spring AI 调用参数。统一使用 {@link DefaultToolCallingChatOptions}
     * （无工具时行为等同普通 options）；存在工具定义时关闭内部工具执行，
     * 保证工具调用以 {@code tool_calls} 形式返回给 AgentScope 调度。
     */
    private ChatOptions buildChatOptions(List<ToolSchema> tools, GenerateOptions options) {
        DefaultToolCallingChatOptions chatOptions = new DefaultToolCallingChatOptions();

        if (!CollectionUtils.isEmpty(tools)) {
            List<ToolCallback> callbacks = new ArrayList<>(tools.size());
            for (ToolSchema schema : tools) {
                if (schema.getName() != null && !schema.getName().matches("[A-Za-z0-9_-]{1,64}")) {
                    log.warn("工具名[{}]不符合 OpenAI 兼容接口要求(^[A-Za-z0-9_-]{1,64}$)，可能导致模型返回 400",
                            schema.getName());
                }
                callbacks.add(new SchemaOnlyToolCallback(schema));
            }
            chatOptions.setToolCallbacks(callbacks);
            // 关键：工具执行权交给 AgentScope ReAct 循环，Spring AI 只负责让模型产出 tool_calls
            chatOptions.setInternalToolExecutionEnabled(false);
        }

        if (options != null) {
            if (options.getTemperature() != null) {
                chatOptions.setTemperature(options.getTemperature());
            }
            if (options.getTopP() != null) {
                chatOptions.setTopP(options.getTopP());
            }
            if (options.getMaxTokens() != null) {
                chatOptions.setMaxTokens(options.getMaxTokens());
            }
            if (options.getTopK() != null) {
                chatOptions.setTopK(options.getTopK());
            }
            if (options.getFrequencyPenalty() != null) {
                chatOptions.setFrequencyPenalty(options.getFrequencyPenalty());
            }
            if (options.getPresencePenalty() != null) {
                chatOptions.setPresencePenalty(options.getPresencePenalty());
            }
        }
        return chatOptions;
    }

    // ==================== 响应侧：Spring AI → AgentScope ====================

    private io.agentscope.core.model.ChatResponse toAgentScopeResponse(ChatResponse chunk) {
        List<ContentBlock> content = new ArrayList<>();
        String finishReason = null;

        if (!CollectionUtils.isEmpty(chunk.getResults())) {
            for (Generation generation : chunk.getResults()) {
                AssistantMessage output = generation.getOutput();
                if (output != null) {
                    if (StringUtils.hasText(output.getText())) {
                        content.add(TextBlock.builder().text(output.getText()).build());
                    }
                    for (AssistantMessage.ToolCall toolCall : output.getToolCalls()) {
                        // 增量语义：参数原始片段放 content，交给 ToolCallsAccumulator 聚合
                        content.add(new ToolUseBlock(
                                toolCall.id(), toolCall.name(), null, toolCall.arguments(), null));
                    }
                }
                ChatGenerationMetadata genMetadata = generation.getMetadata();
                if (genMetadata != null && StringUtils.hasText(genMetadata.getFinishReason())
                        && !"null".equals(genMetadata.getFinishReason())) {
                    finishReason = genMetadata.getFinishReason();
                }
            }
        }

        io.agentscope.core.model.ChatResponse.Builder builder = io.agentscope.core.model.ChatResponse
                .builder()
                .content(content)
                .finishReason(finishReason);

        if (chunk.getMetadata() != null) {
            Usage usage = chunk.getMetadata().getUsage();
            if (usage != null && (usage.getPromptTokens() != null || usage.getCompletionTokens() != null)) {
                builder.usage(ChatUsage.builder()
                        .inputTokens(usage.getPromptTokens() != null ? usage.getPromptTokens() : 0)
                        .outputTokens(usage.getCompletionTokens() != null ? usage.getCompletionTokens() : 0)
                        .build());
            }
        }
        return builder.build();
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    /**
     * 仅承载工具定义的 {@link ToolCallback}：内部执行已关闭，{@link #call} 永远不会被触发。
     */
    private static final class SchemaOnlyToolCallback implements ToolCallback {

        private final ToolDefinition definition;

        private SchemaOnlyToolCallback(ToolSchema schema) {
            this.definition = ToolDefinition.builder()
                    .name(schema.getName())
                    .description(schema.getDescription())
                    .inputSchema(JsonUtil.toJsonString(schema.getParameters()))
                    .build();
        }

        @Override
        public ToolDefinition getToolDefinition() {
            return definition;
        }

        @Override
        public String call(String toolInput) {
            throw new UnsupportedOperationException(
                    "工具执行由 AgentScope 调度，Spring AI 侧 ToolCallback 仅用于声明工具定义");
        }
    }
}
