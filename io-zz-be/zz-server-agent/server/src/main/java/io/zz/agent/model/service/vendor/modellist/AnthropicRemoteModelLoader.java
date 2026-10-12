package io.zz.agent.model.service.vendor.modellist;

import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Anthropic 协议的模型列表加载器：{@code GET {baseUrl}{modelsPath}} +
 * {@code x-api-key} / {@code anthropic-version}，名称取 {@code display_name}。
 */
@Component
public class AnthropicRemoteModelLoader extends AbstractRemoteModelLoader {

    private static final String ANTHROPIC_VERSION = "2023-06-01";

    @Override
    protected Map<String, String> headers(String apiKey) {
        return Map.of(
                "x-api-key", apiKey,
                "anthropic-version", ANTHROPIC_VERSION);
    }

    @Override
    protected String nameField() {
        return "display_name";
    }
}
