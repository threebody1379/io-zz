package io.zz.agent.graph.factory.impl.hook;

import com.alibaba.cloud.ai.graph.agent.interceptor.ModelCallHandler;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelInterceptor;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelRequest;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelResponse;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.util.StringUtils;

/**
 * 两步 RAG 的上下文注入拦截器：读取 {@link RAGAgentHook} 在 {@code BEFORE_AGENT} 阶段
 * 写入 {@code ModelRequest.context} 的知识库上下文，拼接到 SystemMessage 上，
 * 使模型每次调用都能基于检索到的事实作答（检索本身只发生一次）。
 * <p>
 * 由 {@link RAGAgentHook#getModelInterceptors()} 提供给框架，无需单独注册为 Bean。
 */
public class RAGModelInterceptor extends ModelInterceptor {

    private static final String CONTEXT_TEMPLATE = """
            请优先依据下面提供的「知识库上下文」回答用户问题；若上下文中没有相关信息，请如实说明，不要编造。

            ===== 知识库上下文 =====
            %s
            ========================
            """;

    @Override
    public String getName() {
        return "RAGModelInterceptor";
    }

    @Override
    public ModelResponse interceptModel(ModelRequest request, ModelCallHandler handler) {
        Object context = request.getContext() == null ? null : request.getContext().get(RAGAgentHook.RAG_CONTEXT_KEY);
        if (!(context instanceof String ragContext) || !StringUtils.hasText(ragContext)) {
            return handler.call(request);
        }

        String existing = request.getSystemMessage() != null ? request.getSystemMessage().getText() : "";
        String enhancedSystemPrompt = StringUtils.hasText(existing)
                ? existing + System.lineSeparator() + System.lineSeparator() + CONTEXT_TEMPLATE.formatted(ragContext)
                : CONTEXT_TEMPLATE.formatted(ragContext);
        ModelRequest enhancedRequest = ModelRequest.builder(request)
                .systemMessage(new SystemMessage(enhancedSystemPrompt))
                .build();
        return handler.call(enhancedRequest);
    }
}
