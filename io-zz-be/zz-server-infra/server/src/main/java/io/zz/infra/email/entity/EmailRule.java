package io.zz.infra.email.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.toolkit.RateLimitRule;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 邮件规则配置
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "email_rule", autoResultMap = true)
public class EmailRule extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 规则名称（展示用）
     */
    private String name;

    /**
     * 规则编码（唯一键；调用方入参 emailParam.code 对应此字段）
     */
    private String code;

    /**
     * 默认主题（调用方未传 subject 时使用）
     */
    private String defaultSubject;

    /**
     * 使用的邮件供应商编码（对应 email_provider.code）
     */
    private String providerCode;

    /**
     * 默认收件人（逗号分隔邮箱；调用方未传 recipients 时使用）
     */
    private String defaultRecipients;

    /**
     * 内容构建 Bean 名称：simpleBuilder / freemarkerBuilder / pathFreemarkerBuilder
     */
    private String contentBuilder;

    /**
     * 模板内容（freemarker / 纯文本模板，具体语义由 contentBuilder 决定）
     */
    private String templateContent;

    /**
     * 优先级（数值越小优先级越高）
     */
    private Integer priority;

    /**
     * 规则状态：PENDING / ENABLED / DISABLED
     */
    private Status status;

    /**
     * 发送限制规则（JSON；如发送窗口期/同一接收方次数上限），为空表示不限流
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private RateLimitRule limitRule;

    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        ;

        private final long mask;
        private final String desc;
    }

    public enum Status {
        PENDING,
        ENABLED,
        DISABLED,
    }
}
