package io.zz.ecs.member.account.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 会员账户冻结记录：冻结 -> 扣减（SUCCESS）/ 取消（CANCELED）两态终结。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "member_account_freeze", autoResultMap = true)
public class MemberAccountFreeze extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 会员ID */
    private Long memberId;

    /** 账户ID */
    private Long accountId;

    /** 冻结单号（唯一） */
    private String freezeNo;

    /** 关联交易流水号 */
    private String transNo;

    /** 业务类型（开放字符串，同 MemberAccountTrans.bizType） */
    private String bizType;

    /** 业务单号（同一账户同一 bizType + bizNo 只允许一条冻结中记录） */
    private String bizNo;

    /** 冻结金额 */
    private BigDecimal amount;

    /** 冻结状态 */
    private Status status;

    /** 摘要 */
    private String summary;

    /** 备注 */
    private String remark;

    /** 冻结/操作时间 */
    private LocalDateTime transTime;

    @Getter
    @AllArgsConstructor
    public enum Status {
        FREEZING("冻结中"),
        CANCELED("已取消"),
        SUCCESS("已完成"),
        ;
        private final String desc;
    }
}
