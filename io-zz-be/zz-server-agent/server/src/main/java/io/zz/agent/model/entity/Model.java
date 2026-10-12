package io.zz.agent.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 凭证模型：描述凭证开通的模型及其默认参数与能力位。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "model", autoResultMap = true)
public class Model extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属凭证 {@link ModelCredential#getId()}
     */
    private Long credentialId;

    /**
     * 模型编码，如 qwen-plus
     */
    private String code;

    /**
     * 模型名称
     */
    private String name;

    /**
     * 模型类型
     */
    private Type type;

    /**
     * 默认温度
     */
    private BigDecimal defaultTemperature;

    /**
     * 默认 topP
     */
    private BigDecimal defaultTopP;

    /**
     * 最大上下文 token
     */
    private Integer maxContextTokens;

    /**
     * 优先级，越大越优先
     */
    private Integer weight;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。
     * mask 从 1L &lt;&lt; 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        TOOL_CALL_ENABLED(1L << 0, "支持ToolCall"),
        STREAM_ENABLED(1L << 1, "支持流式"),
        ;

        private final long mask;
        private final String desc;
    }

    /**
     * 模型类型。
     */
    @Getter
    @AllArgsConstructor
    public enum Type {
        CHAT("对话"),
        EMBEDDING("向量"),
        IMAGE("图像"),
        AUDIO("音频"),
        /**
         * 自动从厂商同步、尚未人工归类时使用的占位类型，需管理员手动指定
         */
        UNKNOWN("未知"),
        ;

        private final String desc;
    }
}
