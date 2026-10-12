package io.zz.infra.sms.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.toolkit.RateLimitRule;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sms_template", autoResultMap = true)
public class SmsTemplate extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    private String code;

    private SmsType type;

    private String content;

    private Status status;

    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<ProviderMeta> providers;

    private Integer maxRetryCount;

    /**
     * 发送限制规则（JSON；如发送窗口期/同一接收方次数上限），为空表示不限流
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private RateLimitRule limitRule;

    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class ProviderMeta {
        String code;
        String name;
        /**
         * 供应商侧的模板编码
         */
        String msgCode;

        /**
         * 供应商侧的短信签名（如阿里云签名；模板化供应商按需配置）
         */
        String signName;

        /**
         * 优先级
         */
        Integer priority;
    }

    public enum Status {
        PENDING,
        ENABLED,
        DISABLED,
    }

    public enum SmsType {
        NOTIFY,
        MARKETING,
        VERIFY_CODE;
    }
}
