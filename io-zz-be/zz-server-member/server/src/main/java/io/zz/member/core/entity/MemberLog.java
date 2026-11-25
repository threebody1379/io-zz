package io.zz.member.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.InsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 会员领域通用操作日志（append-only）：用 {@code refType + refId} 把日志挂到领域内任意业务对象上。
 * 目前接入「会员权益」（member_benefit），后续券 / 会员卡 / 账户等只需扩展 {@link RefType}
 * 即可复用同一张表，不需要新建日志表。
 * <p>
 * 只追加不修改：写入口只有 {@link io.zz.member.core.service.MemberLogService#record}，
 * 不提供 upsert / 删除。按 zz-persistence.mdc「append-only 日志表」规范继承 {@link InsertEntity}
 * ——无 tenant_id（可见性由已隔离的父表通过 xxxId 间接决定）、不建 modifier* 列、代码也不写 setModifier。
 * 操作人复用基类 creator / creatorId，不重复声明。
 * <p>
 * 说明：member.sql 中部分历史流水表仍带 modifier* 列，本表按当前规范实现，属已登记的规范例外。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "member_log", autoResultMap = true)
public class MemberLog extends InsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 归属对象类型 */
    private RefType refType;

    /** 归属对象ID（如 member_benefit.id） */
    private Long refId;

    /** 归属对象业务编码（冗余，如 member_benefit.code，便于按编码追溯） */
    private String refNo;

    /**
     * 幂等键：事件驱动写入时填 MQ eventId；业务动作写入时填业务单号前缀（如核销 {@code USE:<bizNo>}）。
     * 唯一键保证重复投递 / 重复提交只落一条日志；非幂等来源为 null，NULL 不参与唯一约束。
     */
    private String eventId;

    /** 关联会员ID（冗余，便于按会员检索其全部领域日志；非会员维度日志填 0） */
    private Long memberId;

    /** 操作类型 */
    private Action action;

    /** 变更前状态（各归属对象自身状态枚举名；非状态类操作为空） */
    private String fromStatus;

    /** 变更后状态（各归属对象自身状态枚举名；非状态类操作为空） */
    private String toStatus;

    /** 日志摘要 */
    private String content;

    /** 日志时间 */
    private LocalDateTime logTime;

    /**
     * 归属对象类型：新增领域对象时在此扩展，无需改表结构。
     * 当前接入会员权益实例与优惠券（模板 / 券实例）；会员卡、账户等后续按需加入。
     */
    @Getter
    @AllArgsConstructor
    public enum RefType {
        BENEFIT("会员权益"),
        COUPON_TEMPLATE("优惠券模板"),
        COUPON("会员优惠券"),
        ;
        private final String desc;
    }

    /**
     * 操作类型：通用动作，不绑定具体业务域；具体业务含义写在 content。
     */
    @Getter
    @AllArgsConstructor
    public enum Action {
        CREATE("创建/发放"),
        UPDATE("变更"),
        STATUS_CHANGE("状态变更"),
        USE("核销/使用"),
        DELETE("删除"),
        ;
        private final String desc;
    }
}
