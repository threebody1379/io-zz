package io.zz.ecs.member.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 会员（客户）主表实体。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "member", autoResultMap = true)
public class Member extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 昵称 */
    private String nickname;

    /** 手机号（加密存储） */
    @EncryptField
    private String phone;

    /** 会员等级（0 表示普通会员） */
    private Integer level;

    /** 积分 */
    private Integer points;

    /** 账户余额 */
    private BigDecimal balance;

    /** 状态：ENABLE / DISABLE */
    private String status;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。
     * mask 从 1L << 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        VERIFIED(1L << 0, "已实名"),
        BLACKLIST(1L << 1, "黑名单"),
        ;

        private final long mask;
        private final String desc;
    }
}
