package io.zz.sns.external.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.mask.MaskType;
import io.zz.support.dao.entity.UpsertEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 账号运行时令牌（1:1 从属于 {@link Account}）。
 * <p>
 * 只放高频变化的 token 状态；静态的 appId / appSecret / config 放 {@link Account}。
 * 无 tenant_id，继承 {@link UpsertEntity}：可见性由父账号隔离，以本表为入口的查询必须先经父账号校验归属。
 * 敏感字段用 @EncryptField 加密落库；不设 expiredToken 字段，过期由 expires_at 绝对时间表达。
 * 刷新写回走 version CAS，失败原因脱敏后写入 lastRefreshError。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_external_account_token", autoResultMap = true)
public class AccountToken extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属账号 sns_external_account.id */
    private Long accountId;

    /** 当前访问令牌（加密存储；已过期旧 token 不保留明文） */
    @EncryptField(maskType = MaskType.GENERAL)
    private String accessToken;

    /** 刷新令牌（加密存储；微信应用级 token 无此值） */
    @EncryptField(maskType = MaskType.GENERAL)
    private String refreshToken;

    /** 小红书个人号 cookie 方案时使用（加密存储） */
    @EncryptField(maskType = MaskType.GENERAL)
    private String cookie;

    /** token 类型，如 Bearer */
    private String tokenType;

    /** 授权范围 */
    private String scope;

    /** access_token 绝对过期时间（写入时已预留 5 分钟 skew） */
    private LocalDateTime expiresAt;

    /** refresh_token 绝对过期时间 */
    private LocalDateTime refreshExpiresAt;

    private TokenStatus status;

    private LocalDateTime lastRefreshTime;

    /** 最近一次刷新失败原因（脱敏后写入） */
    private String lastRefreshError;

    /** 乐观锁版本号：刷新写回时 CAS */
    private Integer version;

    @Getter
    @AllArgsConstructor
    public enum TokenStatus {
        VALID("有效"),
        REFRESH_FAILED("刷新失败"),
        REVOKED("已撤销，需重新授权"),
        ;

        private final String desc;
    }
}
