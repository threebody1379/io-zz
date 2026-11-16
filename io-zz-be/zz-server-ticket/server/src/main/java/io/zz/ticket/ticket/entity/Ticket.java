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
 * 分类 / 优先级 / 状态均为代码化枚举，前端通过 {@code /ticket/ticket/web-options} 取字典。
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

    /** 分类，见 {@link Category} */
    private Category category;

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

    /** 处理班组ID（ticket_group.id）；为空表示未分派到班组 */
    private Long handleGroupId;

    /** 处理班组名称快照 */
    private String handleGroupName;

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

    /** 分类枚举（枚举名即存储值，如 FAULT） */
    @Getter
    @AllArgsConstructor
    public enum Category {
        CONSULT("咨询"),
        FAULT("报障"),
        DEMAND("需求"),
        COMPLAINT("投诉"),
        ;

        private final String desc;
    }
}
