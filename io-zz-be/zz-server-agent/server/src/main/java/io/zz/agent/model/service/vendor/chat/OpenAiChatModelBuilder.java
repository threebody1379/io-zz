package io.zz.agent.model.service.vendor.chat;

import io.zz.agent.model.service.vendor.ChatModelBuilder;
import io.zz.agent.model.service.vendor.ModelMeta;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * OpenAI 兼容协议的对话模型构建器：{@code POST {baseUrl}{chatPath}}。
 * <p>
 * 百炼兼容模式、火山方舟等厂商的对话接口同样兼容该协议，直接复用本实现。
 */
@Component
public class OpenAiChatModelBuilder implements ChatModelBuilder {

    @Override
    public OpenAiChatModel buildChatModel(ModelMeta meta) {
        // spring-ai 2.0.0-M2 起 baseUrl/apiKey 归属 OpenAiApi，不在 OpenAiChatOptions 上
        OpenAiApi openAiApi = OpenAiApi.builder()
                .baseUrl(meta.getBaseUrl())
                .apiKey(meta.getApiKey())
                // 路径已在 ModelMeta 里解析完（厂商配置 → 协议默认 → 版本段对齐）
                .completionsPath(meta.getChatPath())
                .build();
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(meta.getModelCode())
                .temperature(Optional.ofNullable(meta.getModelDefaultTemperature()).map(BigDecimal::doubleValue).orElse(null))
                .topP(Optional.ofNullable(meta.getModelDefaultTopP()).map(BigDecimal::doubleValue).orElse(null))
                .maxTokens(meta.getModelMaxContextTokens())
                .build();
        return OpenAiChatModel.builder()
                .openAiApi(openAiApi)
                .defaultOptions(options)
                .build();
    }
}
