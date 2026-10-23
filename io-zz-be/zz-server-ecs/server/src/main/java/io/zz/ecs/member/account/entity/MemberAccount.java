package io.zz.ecs.member.account.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 会员账户：每个会员拥有积分账户与余额账户两个账户。
 * 金额只能通过账户交易（process）变更，upsert 不允许直接改金额。
 * 不变量：totalAmount = availableAmount + frozenAmount。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "member_account", autoResultMap = true)
public class MemberAccount extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 会员ID */
    private Long memberId;

    /** 账户类型：POINTS-积分账户 / BALANCE-余额账户 */
    private Type type;

    /** 账户名称 */
    private String name;

    /** 总金额（= 可用金额 + 冻结金额） */
    private BigDecimal totalAmount;

    /** 冻结金额 */
    private BigDecimal frozenAmount;

    /** 可用金额 */
    private BigDecimal availableAmount;

    /** 状态 */
    private EnableEnum status;

    @Getter
    @AllArgsConstructor
    public enum Type {
        POINTS("积分账户"),
        BALANCE("余额账户"),
        ;
        private final String desc;
    }
}
