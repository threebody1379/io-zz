package io.zz.wms.quality.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 质检不合格处置记录：不合格后每一个处置动作一条，记录申请、审批结果与执行回写。
 * <p>
 * 处置类型区分「复检 / 让步接收 / 挑选 / 退货 / 报废 / 返工」；审批由上层流程或外部系统驱动，
 * WMS 只落审批结果与执行状态，不内建审批引擎。处置产生的库存变动由服务层调 core 引擎生成
 * 流水（source_type=QUALITY_TASK, source_id=任务 id），本表只存执行回写与关联，不存库存余额。
 * 从属于已隔离的父表 {@link QualityTask}，不建 tenant_id、继承 {@link UpsertEntity}；
 * 以本表为入口的查询必须先经父表确认归属。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_quality_disposition", autoResultMap = true)
public class QualityDisposition extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属质检任务 wms_quality_task.id */
    private Long taskId;

    /** 触发本次处置的检验记录 wms_quality_inspection.id */
    private Long inspectionId;

    /** 处置类型：RECHECK / CONCESSION / SORT / RETURN / SCRAP / REWORK */
    private DispositionType type;

    /** 处置状态：PENDING / APPROVED / REJECTED / EXECUTED / CANCELLED */
    private DispositionStatus status;

    /** 处置数量：支持部分处置（部分退货 / 部分报废等），全部处置时等于不合格数量 */
    private BigDecimal qty;

    /** 处置原因 / 申请说明 */
    private String reason;

    /** 关联退货 / 报废等上层单据号（写入时快照） */
    private String relatedOrderNo;

    /** 处置执行后产生的新检验记录 wms_quality_inspection.id（复检 / 挑选 / 返工后复检） */
    private Long resultInspectionId;

    /** 申请人 id */
    private Long applicantId;

    /** 申请人（写入时冗余快照） */
    private String applicant;

    /** 申请时间 */
    private LocalDateTime applyTime;

    /** 审批结果：APPROVE 通过 / REJECT 驳回（上层审批驱动，由接口回写） */
    private ApprovalResult approvalResult;

    /** 审批人 id */
    private Long approverId;

    /** 审批人（写入时冗余快照） */
    private String approver;

    /** 审批时间 */
    private LocalDateTime approveTime;

    /** 审批意见 */
    private String approveRemark;

    /** 执行人 id */
    private Long executorId;

    /** 执行人（写入时冗余快照） */
    private String executor;

    /** 执行时间 */
    private LocalDateTime executeTime;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    private Integer version;

    @Getter
    @AllArgsConstructor
    public enum DispositionType {
        RECHECK("复检"),
        CONCESSION("让步接收"),
        SORT("挑选"),
        RETURN("退货"),
        SCRAP("报废"),
        REWORK("返工"),
        ;

        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum DispositionStatus {
        PENDING("待审批"),
        APPROVED("审批通过待执行"),
        REJECTED("审批驳回"),
        EXECUTED("已执行"),
        CANCELLED("已取消"),
        ;

        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum ApprovalResult {
        APPROVE("通过"),
        REJECT("驳回"),
        ;

        private final String desc;
    }
}
