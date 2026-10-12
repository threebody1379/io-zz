package io.zz.agent.model.service.impl;

import com.google.common.base.Strings;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.collect.Iterables;
import io.zz.agent.model.entity.Model;
import io.zz.agent.model.entity.ModelVendor;
import io.zz.agent.model.service.ModelCredentialService;
import io.zz.agent.model.service.ModelSelector;
import io.zz.agent.model.service.ModelService;
import io.zz.agent.model.service.ModelVendorService;
import io.zz.agent.model.service.vendor.ChatModelBuilder;
import io.zz.agent.model.service.vendor.EmbeddingModelBuilder;
import io.zz.agent.model.service.vendor.ModelMeta;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 模型选择器实现。
 * <p>
 * 职责只有两件：
 * <ol>
 *     <li>按凭证编码查出「凭证 + 厂商 + 模型」的合并快照 {@link ModelMeta}（带 5 分钟缓存），
 *         并把端点路径按「厂商配置 → 协议默认 → baseUrl 版本段对齐」解析好；</li>
 *     <li>按协议（{@link ModelVendor.ProtocolType}）声明的构建器类型，从容器取
 *         {@link ChatModelBuilder} / {@link EmbeddingModelBuilder} 实例来构造 Spring AI 客户端。</li>
 * </ol>
 * 协议与实现类的绑定关系全部声明在 {@link ModelVendor.ProtocolType} 上：新增协议只需加枚举值 +
 * 实现两个构建器接口并注册成 Bean，本类无需改动。
 */
@Service
@RequiredArgsConstructor
public class ModelSelectorImpl implements ModelSelector {

    /** ModelMeta 缓存时长：凭证/厂商/模型变更后最多 5 分钟生效（无失效事件） */
    private static final Duration CACHE_EXPIRE_AFTER_WRITE = Duration.ofMinutes(5);

    /** 按协议类型动态取构建器 Bean，因此需要容器而非固定注入 */
    private final ApplicationContext applicationContext;
    private final ModelCredentialService credentialService;
    private final ModelVendorService vendorService;

    private final LoadingCache<String, List<ModelMeta>> cache = CacheBuilder.newBuilder()
            .expireAfterWrite(CACHE_EXPIRE_AFTER_WRITE)
            .build(new CacheLoader<>() {
                @Override
                public List<ModelMeta> load(String key) throws Exception {
                    ModelCredentialService.ModelCredentialDTO credential = credentialService.list(ModelCredentialService.ListReq.builder()
                            .code(key)
                            .status(EnableEnum.ENABLE)
                            .needModels(true)
                            .needPlain(true)
                            .build()).stream().findFirst().orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("{}已经过期", key));

                    ModelVendorService.VendorDTO vendor = vendorService.list(ModelVendorService.ListReq.builder()
                            .ids(Set.of(credential.getVendorId())).build()).stream().findFirst()
                            .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("凭证关联的厂商不存在[{}]", credential.getVendorId()));

                    List<ModelService.ModelDTO> models = Optional.ofNullable(credential.getModels()).orElse(List.of()).stream()
                            .filter(p -> p.getStatus() == EnableEnum.ENABLE)
                            .toList();

                    if (CollectionUtils.isEmpty(models) || credential.getApiKey() == null || credential.getApiKey().isBlank()) {
                        return List.of();
                    }

                    ModelVendor.ProtocolType protocolType = vendor.getProtocolType();
                    return models.stream()
                            .map(m -> ModelMeta.builder()
                                    .code(credential.getCode())
                                    .name(credential.getName())
                                    .baseUrl(vendor.getBaseUrl())
                                    // 端点路径：厂商配置优先，未配置取协议默认值，并对齐 baseUrl 的版本段
                                    .chatPath(resolvePath(vendor.getBaseUrl(), protocolType.getChatPath(), vendor.getChatPath()))
                                    .embeddingPath(resolvePath(vendor.getBaseUrl(), protocolType.getEmbeddingPath(), vendor.getEmbeddingPath()))
                                    .protocolType(protocolType)
                                    .apiKey(credential.getApiKey())
                                    .modelCode(m.getCode())
                                    .modelName(m.getName())
                                    .modelType(m.getType())
                                    .modelDefaultTemperature(m.getDefaultTemperature())
                                    .modelDefaultTopP(m.getDefaultTopP())
                                    .modelMaxContextTokens(m.getMaxContextTokens())
                                    .modelWeight(m.getWeight())
                                    .build())
                            .toList();
                }
            });

    @Override
    public Optional<ChatModel> getModelByCode(GetModelReq req) {
        Zssert.checkStringNotEmpty(req.getCredentialCode(), "模型凭证Code不能为空");
        List<ModelMeta> metas = cache.getUnchecked(req.getCredentialCode());
        List<ModelMeta> candidate = metas.stream()
                .filter(p -> Strings.isNullOrEmpty(req.getModelCode()) || p.getModelCode().equals(req.getModelCode()))
                .filter(p -> req.getModelType() == null || p.getModelType() == req.getModelType())
                .toList();
        //TODO 根据weight选中一个
        return candidate.stream().findFirst().map(this::buildChatModel);
    }

    @Override
    public Optional<EmbeddingModel> getEmbeddingModelByCode(GetModelReq req) {
        Zssert.checkStringNotEmpty(req.getCredentialCode(), "模型凭证Code不能为空");
        List<ModelMeta> metas = cache.getUnchecked(req.getCredentialCode());
        // 未指定模型类型时，默认按向量类型过滤
        Model.Type targetType = req.getModelType() == null ? Model.Type.EMBEDDING : req.getModelType();
        List<ModelMeta> candidate = metas.stream()
                .filter(p -> Strings.isNullOrEmpty(req.getModelCode()) || p.getModelCode().equals(req.getModelCode()))
                .filter(p -> p.getModelType() == targetType)
                .toList();
        //TODO 根据weight选中一个
        Integer dimensions = req.getDimensions();
        return candidate.stream().findFirst().map(meta -> buildEmbeddingModel(meta, dimensions));
    }

    /** 按协议声明的实现类型取对话模型构建器并构建 */
    private ChatModel buildChatModel(ModelMeta meta) {
        ChatModelBuilder builder = resolveBuilder(meta.getProtocolType(), meta.getProtocolType().getChatBuilder(), "对话");
        return builder.buildChatModel(meta);
    }

    /** 按协议声明的实现类型取向量模型构建器并构建 */
    private EmbeddingModel buildEmbeddingModel(ModelMeta meta, Integer dimensions) {
        EmbeddingModelBuilder builder = resolveBuilder(meta.getProtocolType(), meta.getProtocolType().getEmbeddingBuilder(), "向量");
        return builder.buildEmbeddingModel(meta, dimensions);
    }

    /**
     * 取协议绑定的构建器 Bean。
     *
     * @param protocolType 协议（仅用于报错信息）
     * @param builderType  {@link ModelVendor.ProtocolType} 上声明的实现类，协议不支持该能力时为 null
     * @param modelKind    能力名称（对话 / 向量），仅用于报错信息
     * @return 构建器 Bean
     */
    private <T> T resolveBuilder(ModelVendor.ProtocolType protocolType, Class<? extends T> builderType, String modelKind) {
        Zssert.checkNonNull(builderType, ResultCode.INVALID_PARAMS,
                "协议[{}]暂未支持{}模型构建", protocolType, modelKind);
        ObjectProvider<? extends T> provider = applicationContext.getBeanProvider(builderType);
        T builder = provider.getIfAvailable();
        Zssert.checkNonNull(builder, ResultCode.INVALID_PARAMS,
                "协议[{}]的{}模型构建器[{}]未注册为 Bean", protocolType, modelKind, builderType.getSimpleName());
        return builder;
    }

    /**
     * 端点路径解析：厂商配置优先，未配置取协议默认值；再对齐 baseUrl 的版本段。
     * <p>
     * 最终请求地址是 {@code baseUrl + path}：若 baseUrl 已是 {@code .../compatible-mode/v1}，
     * 而路径又自带 {@code /v1}（协议默认值或厂商手写），会拼成 {@code .../v1/v1/embeddings}
     * 被上游 404，这里统一去掉重复的版本前缀。
     *
     * @param protocolDefault 协议的默认路径（{@link ModelVendor.ProtocolType}），可为 null
     * @param configuredPath  厂商配置的路径，优先级更高，可为空
     * @return 最终路径；两者都没有时为 null（交给下游的断言报错）
     */
    private static String resolvePath(String baseUrl, String protocolDefault, String configuredPath) {
        String path = StringUtils.defaultIfBlank(StringUtils.trim(configuredPath), protocolDefault);
        if (StringUtils.isBlank(path)) {
            return path;
        }
        // 只在「版本段 + /」时才剥，避免误伤 /v1abc 这类路径
        String versionSegment = versionSegment(baseUrl);
        return path.startsWith(versionSegment + "/") ? StringUtils.substring(path, versionSegment.length()) : path;
    }

    /**
     * 取 baseUrl 末段的版本段：{@code https://x/compatible-mode/v1} → {@code /v1}；
     * 裸域名（{@code https://api.openai.com}）或末段不是 {@code vN} 时返回空串。
     */
    private static String versionSegment(String baseUrl) {
        String lastSegment = Iterables.getLast(UriComponentsBuilder
                .fromUriString(StringUtils.trimToEmpty(baseUrl))
                .build()
                .getPathSegments(), "");
        return lastSegment.matches("v\\d+") ? "/" + lastSegment : "";
    }
}
