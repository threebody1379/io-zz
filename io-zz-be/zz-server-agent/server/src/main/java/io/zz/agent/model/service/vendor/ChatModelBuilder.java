package io.zz.agent.model.service.vendor;

import io.zz.agent.model.service.vendor.chat.OpenAiChatModelBuilder;
import org.springframework.ai.chat.model.ChatModel;

/**
 * 对话模型构建器：把「凭证 + 厂商 + 模型」配置构造成 Spring AI 的 {@link ChatModel}。
 * <p>
 * 每个协议一种实现（如 {@link OpenAiChatModelBuilder}），实现类在
 * {@code ModelVendor.ProtocolType} 上登记，由 {@code ModelSelectorImpl} 按协议从容器取实例调用；
 * 必须注册成 Spring Bean（{@code @Component}）。
 */
public interface ChatModelBuilder {

    /**
     * 构建对话模型客户端。
     *
     * @param meta 凭证/厂商/模型合并配置（端点路径已解析完）
     * @return Spring AI 对话模型
     */
    ChatModel buildChatModel(ModelMeta meta);
}
