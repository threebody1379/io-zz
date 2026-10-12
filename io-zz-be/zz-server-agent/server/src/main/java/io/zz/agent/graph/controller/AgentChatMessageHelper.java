package io.zz.agent.graph.controller;

import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.entity.AgentUserMsg;
import io.zz.agent.agent.message.AgentMessage;
import io.zz.agent.agent.message.data.MediaContent;
import io.zz.agent.agent.message.data.MediaContent.MediaItem;
import io.zz.agent.agent.message.data.ReferenceContent;
import io.zz.agent.agent.message.data.TextContent;
import io.zz.agent.agent.message.data.ToolContent;
import com.alibaba.cloud.ai.graph.streaming.OutputType;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.content.Media;
import org.springframework.util.CollectionUtils;
import org.springframework.util.MimeType;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 对话消息构建器：把框架侧的流式 {@link Message} 收敛成与 {@link AgentMessage} 同构的待落库
 * {@link AgentUserMsg}，以及把 HTTP 入参组装成模型消息，让 {@link AgentChatController} 只负责驱动 SSE 流。
 * <p>
 * 媒体一律<b>只取引用</b>（URL / id），绝不内联字节——框架会把消息序列化进
 * {@code GRAPH_CHECKPOINT.state_data}，内联字节会让 checkpoint 体积直接爆炸。
 * <p>
 * 用法：
 * <pre>
 *     List&lt;Message&gt; inputs = AgentChatMessageHelper.toUserMessages(text, media);
 *     AgentChatMessageHelper.Recorder recorder = AgentChatMessageHelper.recorder(threadId, agentCode, agentType, finalOutputKey);
 *     ... recorder.accept(message, outputKey);   // 每条流式消息采集一次，带上其产出节点键
 *     List&lt;AgentUserMsg&gt; msgs = recorder.toMsgs(session.getId());
 * </pre>
 */
final class AgentChatMessageHelper {

    private AgentChatMessageHelper() {
    }

    /**
     * 组装入参消息：文本 + 多模态分片（{@link Media} 用 {@link URI} 承载）。
     * <p>
     * 没有 url 或 mimeType 的分片会被跳过（模型拿不到它就等于没有）。
     */
    static List<Message> toUserMessages(String text, List<MediaItem> media) {
        List<Media> medias = new ArrayList<>();
        if (!CollectionUtils.isEmpty(media)) {
            for (MediaItem item : media) {
                if (!StringUtils.hasText(item.getUrl()) || !StringUtils.hasText(item.getMimeType())) {
                    continue;
                }
                medias.add(Media.builder()
                        .mimeType(MimeType.valueOf(item.getMimeType()))
                        .data(URI.create(item.getUrl()))
                        .id(item.getFileId())
                        .name(item.getName())
                        .build());
            }
        }
        return List.of(UserMessage.builder()
                .text(Optional.ofNullable(text).orElse(""))
                .media(medias)
                .build());
    }

    /**
     * 一轮对话的流式消息采集器：助手增量文本 / 助手多模态 / 工具结果都攒在这里，
     * 流结束后一次性转成与 {@link AgentMessage} 同构的待落库消息。
     * <p>
     * 助手输出<b>按产出键（outputKey）分组</b>，每个 agent 一行，历史记录据此按 agent 隔离 / 折叠；
     * 全程纯内存，不在流里做阻塞写库。
     */
    static Recorder recorder(String threadId, String agentCode, AgentDsl.Type agentType, String finalOutputKey) {
        return new Recorder(threadId, agentCode, agentType, finalOutputKey);
    }

    static final class Recorder {

        private final String threadId;
        private final String agentCode;
        private final AgentDsl.Type agentType;
        private final String finalOutputKey;

        /**
         * 按产出键分组的助手增量文本（每个 agent 一行）
         */
        private final Map<String, StringBuilder> agentText = new LinkedHashMap<>();
        /**
         * 按产出键分组的助手多模态：按引用去重（流式分片可能重复下发），保留首次出现顺序
         */
        private final Map<String, Map<String, MediaItem>> agentMedia = new LinkedHashMap<>();
        private final List<ToolRow> toolResults = new ArrayList<>();
        /**
         * 本轮回答命中的知识库引用（{@code RAGAgentHook} 召回成功后回填），为空表示该轮未命中
         */
        private List<ReferenceContent.RagReference> references = List.of();

        private Recorder(String threadId, String agentCode, AgentDsl.Type agentType, String finalOutputKey) {
            this.threadId = threadId;
            this.agentCode = agentCode;
            this.agentType = agentType;
            this.finalOutputKey = finalOutputKey;
        }

        /**
         * 采集一条框架消息：助手增量文本按产出键拼接、助手多模态去重留存、工具结果逐条留存。
         * <p>
         * {@code type} 为 {@link AgentChatController#resolveOutputType} 还原后的语义类型：
         * 仅 {@code *_STREAMING} 的增量文本参与拼接；终态聚合全文（{@code *_FINISHED}）只在
         * 该产出键没有任何增量文本时兜底，避免与流式累加重复落库（框架每个流式 LLM 节点收尾
         * 会再补发一帧聚合全文）。
         *
         * @param outputKey 该消息产出节点键（{@link AgentChatController} 由 {@code NodeOutput} 解析）
         * @param type      还原后的语义类型（子图内联后已修复前缀退化问题）
         */
        void accept(Message message, String outputKey, OutputType type) {
            if (message instanceof AssistantMessage assistant) {
                if (StringUtils.hasText(assistant.getText())) {
                    StringBuilder sb = agentText.computeIfAbsent(outputKey, k -> new StringBuilder());
                    boolean streaming = type != null && type.name().endsWith("_STREAMING");
                    if (streaming || sb.length() == 0) {
                        sb.append(assistant.getText());
                    }
                }
                if (!CollectionUtils.isEmpty(assistant.getMedia())) {
                    Map<String, MediaItem> media = agentMedia.computeIfAbsent(outputKey, k -> new LinkedHashMap<>());
                    assistant.getMedia().stream()
                            .map(AgentChatMessageHelper::toMediaItem)
                            .forEach(item -> media.putIfAbsent(mediaKey(item), item));
                }
            }
            if (message instanceof ToolResponseMessage toolResponse) {
                toolResponse.getResponses()
                        .forEach(r -> toolResults.add(new ToolRow(outputKey, ToolContent.builder()
                                .id(r.id())
                                .name(r.name())
                                .result(r.responseData())
                                .build())));
            }
        }

        /**
         * 回填召回命中的知识库引用（由 {@code RAGAgentHook} 产出）。
         * <p>
         * 多个知识库 / 多个 RAG 子 Agent 的引用会分批到达，这里累加而非覆盖，
         * 落库时再统一挂到最终答案那一行。
         */
        void references(List<ReferenceContent.RagReference> references) {
            if (!CollectionUtils.isEmpty(references)) {
                this.references = this.references.isEmpty()
                        ? List.copyOf(references)
                        : Stream.concat(this.references.stream(), references.stream()).toList();
            }
        }

        /**
         * 转成待落库消息：工具结果在前、助手总结在后，顺序即对话顺序。
         * 助手按产出键分组，每个 agent 一行（含其 {@code outputKey}），供历史记录按 agent 折叠。
         */
        List<AgentUserMsg> toMsgs(Long sessionId) {
            List<AgentUserMsg> msgs = new ArrayList<>();
            for (ToolRow tool : toolResults) {
                msgs.add(row(sessionId, "tool", tool.outputKey(), List.of(AgentMessage.Msg.builder()
                        .type(AgentMessage.Type.tool_result)
                        .mimeType("text/plain")
                        .content(tool.content())
                        .build())));
            }
            for (Map.Entry<String, StringBuilder> entry : agentText.entrySet()) {
                String outputKey = entry.getKey();
                List<AgentMessage.Msg> segments = new ArrayList<>();
                segments.add(AgentMessage.Msg.builder()
                        .type(AgentMessage.Type.delta)
                        .mimeType("text/plain")
                        .content(new TextContent(entry.getValue().toString()))
                        .build());
                List<MediaItem> media = new ArrayList<>(
                        Optional.ofNullable(agentMedia.get(outputKey)).orElse(Map.of()).values());
                if (!media.isEmpty()) {
                    segments.add(AgentMessage.Msg.builder()
                            .type(AgentMessage.Type.media)
                            .content(MediaContent.builder().media(media).build())
                            .build());
                }
                msgs.add(row(sessionId, "assistant", outputKey, segments));
            }
            attachReferences(msgs, sessionId);
            return msgs;
        }

        /**
         * 把知识库引用挂到最终答案那一行：命中优先给「产出键 == 最终输出键」的助手消息，
         * 无最终输出键时挂在最后一条助手消息上；本轮没有助手输出（如召回后中断 / 报错）
         * 则单独存一条引用快照，保证来源不丢。
         * <p>
         * 两种形态各写一处、不双写：答案行只写 {@code ragReferences} 列（与最终答案绑定）；
         * 快照行只写 {@code rag_reference} 消息片段（{@code append} 会丢弃空 msgs 的行，
         * 且快照本身就是一条可按 {@link AgentMessage} 渲染的自包含消息）。
         */
        private void attachReferences(List<AgentUserMsg> msgs, Long sessionId) {
            if (CollectionUtils.isEmpty(references)) {
                return;
            }
            AgentUserMsg answer = null;
            for (AgentUserMsg msg : msgs) {
                if (!"assistant".equals(msg.getRole())) {
                    continue;
                }
                if (!StringUtils.hasText(finalOutputKey) || finalOutputKey.equals(msg.getOutputKey())) {
                    answer = msg;
                }
            }
            if (answer != null) {
                answer.setRagReferences(references);
                return;
            }
            msgs.add(row(sessionId, "system", null, List.of(AgentMessage.Msg.builder()
                    .type(AgentMessage.Type.rag_reference)
                    .mimeType("application/json")
                    .content(ReferenceContent.builder().references(references).build())
                    .build())));
        }

        private AgentUserMsg row(Long sessionId, String role, String outputKey, List<AgentMessage.Msg> msgs) {
            return AgentUserMsg.builder()
                    .sessionId(sessionId)
                    .role(role)
                    .threadId(threadId)
                    .agentCode(agentCode)
                    .agentType(agentType)
                    .outputKey(outputKey)
                    .finalOutputKey(finalOutputKey)
                    .msgs(msgs)
                    .build();
        }
    }

    private record ToolRow(String outputKey, ToolContent content) {
    }

    /**
     * 框架的 {@link Media} 转分片引用：只取引用（URL / id / 文件名），
     * <b>不调 {@code getDataAsByteArray()}</b>，否则整张图会进堆。
     * <p>
     * TODO 助手返回「字节形态」媒体时（{@code Media.getData()} 是 {@code Resource} 而非 {@code URI}）
     * 拿不到 url，落库前会被 {@code AgentUserMsgServiceImpl#normalizeMsgs} 当作脏分片丢弃
     * （只留 id / name / mimeType），这类消息目前无法回看。
     * 待接入对象存储上传后补齐：把字节流式上传换成 URL 再回填 {@code url}
     * （不要读 {@code getDataAsByteArray()} 进堆，走流式上传），并同步去掉 normalizeMsgs 里的丢弃逻辑。
     */
    private static MediaItem toMediaItem(Media media) {
        Object data = media.getData();
        return MediaItem.builder()
                .mimeType(media.getMimeType() == null ? null : media.getMimeType().toString())
                .url(data instanceof URI uri ? uri.toString() : null)
                .fileId(media.getId())
                .name(media.getName())
                .build();
    }

    private static String mediaKey(MediaItem item) {
        return item.getMimeType() + "#" + item.getUrl() + "#" + item.getFileId() + "#" + item.getName();
    }
}
