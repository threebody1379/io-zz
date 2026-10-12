package io.zz.agent.model.service.vendor.modellist;

import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * OpenAI 兼容协议的模型列表加载器：{@code GET {baseUrl}{modelsPath}} + {@code Authorization: Bearer}。
 * <p>
 * 百炼兼容模式、火山方舟的模型列表接口同样兼容该形态，直接复用本实现。
 */
@Component
public class OpenAiRemoteModelLoader extends AbstractRemoteModelLoader {

    @Override
    protected Map<String, String> headers(String apiKey) {
        return Map.of("Authorization", "Bearer " + apiKey);
    }
}
