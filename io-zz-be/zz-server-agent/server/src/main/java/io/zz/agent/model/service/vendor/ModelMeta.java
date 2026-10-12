package io.zz.agent.model.service.vendor;

import io.zz.agent.model.entity.Model;
import io.zz.agent.model.entity.ModelVendor;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 构建模型客户端所需的「凭证 + 厂商 + 模型」合并快照。
 * <p>
 * 由 {@code ModelSelectorImpl} 从凭证/厂商/模型三张表组装（路径已按「厂商配置 → 协议默认 → baseUrl 版本段对齐」解析完），
 * 再交给对应的 {@link ChatModelBuilder} / {@link EmbeddingModelBuilder} 实现构造 Spring AI 客户端，
 * 因此构建器只关心该怎么发请求，不关心配置从哪来。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModelMeta {

    /** 凭证编码 */
    private String code;

    /** 凭证名称 */
    private String name;

    /** 厂商基础地址 */
    private String baseUrl;

    /** 对话端点路径（baseUrl 之上，已解析） */
    private String chatPath;

    /** 向量端点路径（baseUrl 之上，已解析） */
    private String embeddingPath;

    /** 厂商协议：决定用哪个构建器实现 */
    private ModelVendor.ProtocolType protocolType;

    /** 凭证 API Key（明文） */
    private String apiKey;

    /** 模型编码，如 doubao-embedding-vision-251215 */
    private String modelCode;

    /** 模型名称 */
    private String modelName;

    /** 模型类型 */
    private Model.Type modelType;

    private BigDecimal modelDefaultTemperature;

    private BigDecimal modelDefaultTopP;

    private Integer modelMaxContextTokens;

    private Integer modelWeight;
}
