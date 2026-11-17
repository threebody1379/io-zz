package io.zz.ticket.ticket.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 工单主档实体（需租户隔离，表含 tenant_id）。
 * 分类为动态维护的关联表（ticket_category），优先级 / 状态仍为代码化枚举，
 * 前端通过 {@code /ticket/ticket/web-options} 取枚举字典，分类从 {@code /ticket/category/web-options} 取。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "ticket", autoResultMap = true)
public class Ticket extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 工单编号（创建后不可修改，按租户唯一） */
    private String code;

    /** 标题 */
    private String title;

    /** 内容 / 描述 */
    private String content;

    /**
     * 发起工单的业务类型，业务侧大写代码，如 {@code ORDER} 订单 / {@code AFTER_SALE} 售后。
     * 跨域引用，刻意保持 String 不建枚举，避免与上游业务模块耦合。
     */
    private String bizType;

    /** 发起工单的业务单号，如订单上的工单存订单号；为空表示非业务单据发起 */
    private String bizNo;

    /** 工单类型ID（ticket_type.id） */
    private Long typeId;

    /** 工单类型名称快照（创建时写入，后续改类型名称不影响存量） */
    private String typeName;

    /** 分类ID（ticket_category.id，分类为运行时动态维护的树形基础数据） */
    private Long categoryId;

    /** 优先级，见 {@link Priority} */
    private Priority priority;

    /** 状态，见 {@link Status} */
    private Status status;

    /** 处理人ID（未指定时默认当前登录人） */
    private Long assigneeId;

    /** 处理人姓名 */
    private String assigneeName;

    /** 联系人 */
    private String contact;

    /** 联系电话（加密存储） */
    @EncryptField
    private String phone;

    /**
     * 关联的流程实例ID（flow_instance.id）；为空表示当前工单未挂接审批流。
     * 工单关键状态（解决/关闭）经 flow 审批通过后由 flow 终态事件回写。
     */
    private Long flowInstanceId;

    /**
     * 流程实例状态（RUNNING / APPROVED / REJECTED / CANCELLED）快照，列表/详情直接展示。
     */
    private String flowStatus;

    /** 处理工作组ID（flow_work_group.id）；为空表示未分派到工作组 */
    private Long handleWorkGroupId;

    /** 处理工作组名称快照 */
    private String handleWorkGroupName;

    /** SLA 配置ID（创建时快照，后续配置变更不影响存量工单） */
    private Long slaConfigId;

    /** SLA 等级：NORMAL/WARN/URGENT/BREACH/MET/MISSED */
    private SlaLevel slaLevel;

    /** 创建时快照的响应时限（分钟） */
    private Integer slaResponseMinutes;

    /** 创建时快照的解决时限（分钟） */
    private Integer slaResolveMinutes;

    /** 创建时快照的预警阈值（百分比） */
    private Integer slaWarnPercent;

    /** 创建时快照的升级阈值（百分比） */
    private Integer slaEscalatePercent;

    /** 首次响应截止时间（响应后保留用于统计）；为空表示未启用 SLA */
    private LocalDateTime respondDeadline;

    /** 解决截止时间 */
    private LocalDateTime resolveDeadline;

    /** 首次响应时间（claim 或指派到人） */
    private LocalDateTime respondTime;

    /** 解决时间（状态进入 RESOLVED/CLOSED） */
    private LocalDateTime resolveTime;

    /** SLA 暂停开始时间（审批中或人工挂起） */
    private LocalDateTime slaPausedAt;

    /** 累计暂停毫秒数 */
    private Long slaPausedMillis;

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。
     * mask 从 1L << 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        PINNED(1L << 0, "置顶"),
        SLA_PAUSED(1L << 1, "SLA暂停"),
        ;

        private final long mask;
        private final String desc;
    }

    /** SLA 等级（枚举名即存储值） */
    @Getter
    @AllArgsConstructor
    public enum SlaLevel {
        NORMAL("正常"),
        WARN("预警"),
        URGENT("升级"),
        BREACH("超时"),
        MET("达标"),
        MISSED("未达标"),
        ;

        private final String desc;
    }

    /** 优先级枚举（枚举名即存储值，如 HIGH） */
    @Getter
    @AllArgsConstructor
    public enum Priority {
        LOW("低"),
        NORMAL("普通"),
        HIGH("高"),
        URGENT("紧急"),
        ;

        private final String desc;
    }

    /** 状态枚举（枚举名即存储值，如 PENDING） */
    @Getter
    @AllArgsConstructor
    public enum Status {
        PENDING("待处理"),
        PROCESSING("处理中"),
        /** 已提交审批流、等待审批结果（由 flow 终态事件驱动后续状态） */
        APPROVING("审批中"),
        RESOLVED("已解决"),
        CLOSED("已关闭"),
        ;

        private final String desc;
    }
}
