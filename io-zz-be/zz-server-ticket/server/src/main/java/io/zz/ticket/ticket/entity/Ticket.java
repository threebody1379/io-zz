package io.zz.ticket.ticket.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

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

    /** 处理人人员ID（md_person.id，未指定时默认当前登录人对应人员） */
    private Long assigneePersonId;

    /** 处理人姓名快照（MDM 人员） */
    private String assigneePersonName;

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

    /**
     * SLA 档案不落在本表：配置快照、截止时间、响应/解决时间与暂停状态统一见 {@link TicketSla}（一对一）。
     * 主档只保留业务字段，避免每次流转都把 10 余个 SLA 列一起更新。
     */

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。
     * mask 从 1L << 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        PINNED(1L << 0, "置顶"),
        ;

        private final long mask;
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
