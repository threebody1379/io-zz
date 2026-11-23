package io.zz.iam.app.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.DomainType;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.iam.sso.login.LoginType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.Set;

/**
 * 应用：一个账户在一个应用下唯一（iam_account.app_id）
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "iam_app", autoResultMap = true)
public class App extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 应用编码（登录参数 appCode）
     */
    private String code;

    /**
     * 应用名称
     */
    private String name;

    /**
     * 应用领域类型（对应数据库列 app_type）
     */
    @TableField("app_type")
    private DomainType domainType;

    /**
     * 应用密钥（接口签名/服务端调用凭证）
     */
    private String appSecret;

    /**
     * 允许的登录方式，为空表示不限制
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Set<LoginType> allowLoginTypes;

    /**
     * accessToken 有效期（秒），为空使用全局默认
     */
    private Integer accessTokenTtl;

    /**
     * refreshToken 有效期（秒），为空使用全局默认
     */
    private Integer refreshTokenTtl;

    private EnableEnum status;
}
