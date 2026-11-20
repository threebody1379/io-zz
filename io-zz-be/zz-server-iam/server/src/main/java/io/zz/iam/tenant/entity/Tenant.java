package io.zz.iam.tenant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 租户表
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "iam_tenant", autoResultMap = true)
public class Tenant extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 租户编码
     */
    private String code;
    /**
     * 租户名称
     */
    private String name;
    /**
     * 租户类型
     */

    private Type type;
    /**
     * 联系人
     */

    private String contact;
    /**
     * 邮箱
     */
    private String email;
    /**
     * 手机
     */
    private String address;
    /**
     * 网站
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<String> websites;

    /**
     * 过期时间
     */
    private LocalDateTime expireTime;

    @Getter
    @AllArgsConstructor
    public enum Type {
        SYS("系统租户"),
        TENANT("普通租户");
        private final String desc;
    }
}
