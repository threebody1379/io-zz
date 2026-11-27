package io.zz.sns.external.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 粉丝档案：跨平台只存稳定身份与状态，平台差异字段放基类 ext（按 platform/accountType 反序列化强类型扩展）。
 * <p>
 * (tenant_id, platform, account_id, platformFanId) 租户内唯一；union_id 为跨平台打通用的公共列。
 * ext 只放非检索字段；若微信分组 / 标签等需要筛选，须提升为公共列或建专用索引表。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_external_fan", autoResultMap = true)
public class Fan extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Account.Platform platform;

    /** 所属账号 sns_external_account.id */
    private Long accountId;

    /** 平台粉丝 ID（微信 openid / 小红书 userId） */
    private String platformFanId;

    /** 跨平台统一 ID（微信 unionid；小红书为空） */
    private String unionId;

    private String nickname;

    private String avatarUrl;

    /** 关注时间（平台返回时写入） */
    private LocalDateTime followTime;

    private FollowStatus status;

    @Getter
    @AllArgsConstructor
    public enum FollowStatus {
        FOLLOWED("已关注"),
        UNFOLLOWED("已取关"),
        ;

        private final String desc;
    }
}
