package io.zz.infra.email.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.Map;

/**
 * 邮件供应商配置
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "email_provider", autoResultMap = true)
public class EmailProvider extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 配置名称（展示用）
     */
    private String name;

    /**
     * 供应商编码（唯一键，email_rule.provider_code 引用它）
     */
    private String code;

    /**
     * 实现 Provider 接口的 Spring Bean 名称，如 defaultProvider / dummyProvider
     */
    private String bean;

    /**
     * 供应商配置（JSON 字符串；按不同 provider 解析）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> config;

    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        ;

        private final long mask;
        private final String desc;
    }
}
