package io.zz.sns.external.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.sns.external.entity.config.IAccountConfig;
import io.zz.sns.external.entity.config.WechatAccountConfig;
import io.zz.sns.external.entity.config.XhsAccountConfig;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.mask.MaskType;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.Map;

/**
 * SNS 账号主档。
 * <p>
 * 租户隔离：tenant_id = store_id；(platform, accountType, platformAccountId) 租户内唯一。
 * 不经常变化的配置（appId / appSecret / config）放本表；appSecret 用 @EncryptField 加密。
 * 高频变化的 accessToken / refreshToken / cookie 放 1:1 的 {@link AccountToken}，避免刷新时重写本表。
 * config 的 JSON 结构由 {@link AccountType#getConfigClass()} 决定（参照 CouponTemplate），
 * 只放非敏感平台差异配置；新增账号类型只加配置类与枚举项，不改表结构。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_external_account", autoResultMap = true)
public class Account extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 平台大类 */
    private Platform platform;

    /** 账号细分类型：小程序 / 服务号 / 公众号 / 小红书个人号 / 企业号 */
    private AccountType accountType;

    /** 平台账号 ID（微信公众号 appId / 小红书账号 ID），与平台、账号类型共同构成租户内唯一键 */
    private String platformAccountId;

    /** 开发信息 appId（可与平台账号 ID 相同） */
    private String appId;

    /** 应用密钥：加密存储，仅支持 = / IN 等值检索；不经常变化，放主表 */
    @EncryptField(maskType = MaskType.GENERAL)
    private String appSecret;

    /** 账号昵称 */
    private String nickname;

    /** 头像地址 */
    private String avatarUrl;

    private EnableEnum status;

    /**
     * 账号类型专属配置：结构由 {@link AccountType#getConfigClass()} 决定，入库前按类型校验。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> config;

    /** 备注 */
    private String remark;

    /** 平台大类：业务对象统一以此标识所属外部社交网络 */
    @Getter
    @AllArgsConstructor
    public enum Platform {
        WECHAT("微信"),
        XIAOHONGSHU("小红书"),
        ;

        private final String desc;
    }

    /** 账号细分类型：微信的小程序 / 服务号 / 公众号共用 {@link WechatAccountConfig}，差异由适配器子类承载 */
    @Getter
    @AllArgsConstructor
    public enum AccountType {
        MINI_PROGRAM("微信小程序", WechatAccountConfig.class),
        SERVICE_ACCOUNT("微信服务号", WechatAccountConfig.class),
        OFFICIAL_ACCOUNT("微信公众号", WechatAccountConfig.class),
        XHS_PERSONAL("小红书个人号", XhsAccountConfig.class),
        XHS_ENTERPRISE("小红书企业号", XhsAccountConfig.class),
        ;

        private final String desc;
        /** 该类型对应的配置类，用于 config JSON 的反序列化与校验 */
        private final Class<? extends IAccountConfig> configClass;
    }
}
