package io.zz.agent.model.controller;

import io.zz.agent.model.service.ModelSelector;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.web.context.IgnoreAuth;
import io.zz.support.web.response.IgnoreResponseWrapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

/**
 * 智能体对话接口（SSE 流式输出，debug 用）。
 * <p>
 * 事件约定：{@code event: delta} 为增量文本，{@code event: done} 结束标记（data 为 [DONE]）。
 */
@Slf4j
@RestController
@RequestMapping("/model/chat")
@RequiredArgsConstructor
public class ModelChatController {

    private static final String DEFAULT_SYSTEM_PROMPT = "你是 io-zz 平台的智能助手，用简洁、友好的中文回答问题。";

    private final ModelSelector modelSelector;

    @IgnoreAuth
    @IgnoreResponseWrapper
    @PostMapping(value = "/stream/debug", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(@RequestBody ChatReq req) {
        Zssert.checkStringNotEmpty(req.getMessage(), ResultCode.INVALID_PARAMS, "问题不能为空");
        Zssert.checkStringNotEmpty(req.getCredentialCode(), ResultCode.INVALID_PARAMS, "凭证编码不能为空");

        ChatModel chatModel = modelSelector.getModelByCode(ModelSelector.GetModelReq.builder()
                        .credentialCode(req.getCredentialCode())
                        .modelCode(req.getModelCode())
                        .build())
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException(
                        "未找到可用模型：credentialCode={}", req.getCredentialCode()));

        ChatClient chatClient = ChatClient.create(chatModel);
        String system = StringUtils.hasText(req.getSystemPrompt()) ? req.getSystemPrompt() : DEFAULT_SYSTEM_PROMPT;

        Flux<String> deltas = chatClient.prompt()
                .system(system)
                .user(req.getMessage())
                .stream()
                .content()
                .onErrorResume(e -> {
                    log.error("chat stream failed, sessionId={}", req.getSessionId(), e);
                    return Flux.just("调用模型失败：" + e.getMessage());
                });

        return deltas.map(delta -> ServerSentEvent.<String>builder()
                        .event("delta")
                        .data(delta)
                        .build())
                .concatWith(Flux.just(ServerSentEvent.<String>builder()
                        .event("done")
                        .data("[DONE]")
                        .build()));
    }

    /**
     * HTTP 层请求体：credentialCode 决定使用哪个凭证（及其 base-url / 凭证 / 模型）。
     */
    @Data
    public static class ChatReq {
        private String sessionId;
        private String message;
        private String systemPrompt;
        private String credentialCode;
        private String modelCode;
    }
}
