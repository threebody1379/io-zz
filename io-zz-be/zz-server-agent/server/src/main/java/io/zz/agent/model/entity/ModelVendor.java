package io.zz.agent.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.agent.model.service.vendor.ChatModelBuilder;
import io.zz.agent.model.service.vendor.EmbeddingModelBuilder;
import io.zz.agent.model.service.vendor.RemoteModelLoader;
import io.zz.agent.model.service.vendor.chat.OpenAiChatModelBuilder;
import io.zz.agent.model.service.vendor.embedding.OpenAiEmbeddingModelBuilder;
import io.zz.agent.model.service.vendor.embedding.VolcArkMultimodalEmbeddingModelBuilder;
import io.zz.agent.model.service.vendor.modellist.AnthropicRemoteModelLoader;
import io.zz.agent.model.service.vendor.modellist.OpenAiRemoteModelLoader;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 模型厂商（OpenAI、Anthropic、阿里通义等）。
 * <p>
 * 与 {@link ModelCredential}（凭证实例，含 API Key）区分：本表是厂商的静态目录，
 * 描述厂商通用的协议、地址、官网、头像等。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "model_vendor", autoResultMap = true)
public class ModelVendor extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 厂商编码，全系统唯一
     */
    private String code;

    /**
     * 厂商名称
     */
    private String name;

    /**
     * 对话协议类型：决定用哪个 ChatModel 客户端发请求
     */
    private ProtocolType protocolType;

    /**
     * 基础接口地址，如 https://dashscope.aliyuncs.com/compatible-mode/v1
     */
    private String baseUrl;

    /**
     * 模型列表路径（baseUrl 之上的模型列表端点，如 /models）
     */
    private String modelsPath;

    /**
     * 对话路径（baseUrl 之上的对话端点，如 /chat/completions）
     */
    private String chatPath;

    /**
     * Embedding 路径（baseUrl 之上的向量端点，如 /embeddings）
     */
    private String embeddingPath;

    /**
     * 官网地址
     */
    private String website;

    /**
     * 头像地址
     */
    private String avatar;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;

    /**
     * 接入协议：决定用哪套模型构建器与默认端点。
     * <p>
     * 三个路径是「baseUrl 之上」的端点默认值，企业侧（{@code model_vendor} 表）未配置时生效。
     * 默认值与该协议的官方 baseUrl 写法配套：
     * <ul>
     *     <li>OPENAI / ANTHROPIC 官方地址不带版本段，默认路径自带 {@code /v1}；</li>
     *     <li>百炼兼容模式 baseUrl 已带 {@code /v1}，默认路径就不再含 {@code /v1}。</li>
     * </ul>
     * 厂商配置与默认值的取舍、以及与 baseUrl 版本段的对齐由使用方处理
     * （见 {@code ModelSelectorImpl#resolvePath}）。
     * <p>
     * 实现类类型是本枚举的核心配置：对话/向量由 {@code ModelSelectorImpl} 按类型从容器取
     * {@link ChatModelBuilder} / {@link EmbeddingModelBuilder} 构造 Spring AI 客户端，
     * 模型列表由 {@code ModelCredentialServiceImpl} 取 {@link RemoteModelLoader} 拉取，
     * 所以新增协议 = 加一枚枚举值 + 实现对应接口并注册成 Bean，调用方无需改动。
     * 某项能力暂不支持时对应类型留 null，调用时给出明确报错。
     */
    @Getter
    @AllArgsConstructor
    public enum ProtocolType {
        /** OpenAI 兼容协议（baseUrl 例：https://api.openai.com） */
        OPENAI("OpenAI 兼容协议", "/v1/models", "/v1/chat/completions", "/v1/embeddings",
                OpenAiChatModelBuilder.class, OpenAiEmbeddingModelBuilder.class, OpenAiRemoteModelLoader.class),
        /** Anthropic 协议（baseUrl 例：https://api.anthropic.com）；对话/向量构建器尚未实现 */
        ANTHROPIC("Anthropic 协议", "/v1/models", "/v1/messages", null,
                null, null, AnthropicRemoteModelLoader.class),
        /** 阿里云百炼原生（兼容模式）协议（baseUrl 例：https://dashscope.aliyuncs.com/compatible-mode/v1） */
        DASHSCOPE("阿里云百炼原生协议", "/models", "/chat/completions", "/embeddings",
                OpenAiChatModelBuilder.class, OpenAiEmbeddingModelBuilder.class, OpenAiRemoteModelLoader.class),
        /**
         * 火山方舟协议（baseUrl 例：https://ark.cn-beijing.volces.com/api/v3）。
         * <p>
         * 对话与模型列表与 OpenAI 兼容，向量端点不同：多模态向量化走 {@code /embeddings/multimodal}，
         * 且 input 必须是带 type 的对象数组。
         */
        VOLC_ARK("火山方舟协议", "/models", "/chat/completions", "/embeddings/multimodal",
                OpenAiChatModelBuilder.class, VolcArkMultimodalEmbeddingModelBuilder.class, OpenAiRemoteModelLoader.class),
        ;

        private final String desc;

        /** 默认模型列表路径（baseUrl 之上） */
        private final String modelsPath;

        /** 默认对话路径（baseUrl 之上） */
        private final String chatPath;

        /** 默认向量路径（baseUrl 之上）；协议不支持向量时为 null */
        private final String embeddingPath;

        /** 对话模型构建器实现（须为 Spring Bean）；协议不支持对话时为 null */
        private final Class<? extends ChatModelBuilder> chatBuilder;

        /** 向量模型构建器实现（须为 Spring Bean）；协议不支持向量时为 null */
        private final Class<? extends EmbeddingModelBuilder> embeddingBuilder;

        /** 模型列表加载器实现（须为 Spring Bean）；协议不支持时为 null */
        private final Class<? extends RemoteModelLoader> remoteModelLoader;
    }
}
