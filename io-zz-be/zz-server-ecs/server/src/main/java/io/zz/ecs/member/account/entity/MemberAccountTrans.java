package io.zz.ecs.member.account.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 会员账户流水：只追加不修改，direction 区分进项（IN）/ 出项（OUT）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "member_account_trans", autoResultMap = true)
public class MemberAccountTrans extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 会员ID */
    private Long memberId;

    /** 账户ID */
    private Long accountId;

    /** 交易流水号（唯一） */
    private String transNo;

    /**
     * 业务类型（开放字符串，业务方可传自定义编码）。
     * 与积分规则解耦：规则类型调整不影响流水历史数据。
     */
    private String bizType;

    /** 业务单号（如签到记录号、订单号） */
    private String bizNo;

    /** 交易方向：IN-进项 / OUT-出项 */
    private Direction direction;

    /** 交易金额（恒为正数，方向由 direction 表达） */
    private BigDecimal amount;

    /**
     * 交易前账户金额快照（JSON：total/available/frozen/cumulative）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private AmountSnapshot beforeSnapshot;

    /**
     * 交易后账户金额快照（JSON：total/available/frozen/cumulative）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private AmountSnapshot afterSnapshot;

    /** 摘要 */
    private String summary;

    /** 备注 */
    private String remark;

    /** 交易时间 */
    private LocalDateTime transTime;

    /**
     * 交易前后的账户金额快照（JSON 存储，新增金额维度只加本类字段）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AmountSnapshot {
        private BigDecimal total;
        private BigDecimal available;
        private BigDecimal frozen;
        private BigDecimal cumulative;
    }

    @Getter
    @AllArgsConstructor
    public enum Direction {
        IN("进项"),
        OUT("出项"),
        ;
        private final String desc;
    }
}
