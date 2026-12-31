package io.zz.wms.quality.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.core.domain.StockFreeze;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.quality.domain.QualityDisposition;
import io.zz.wms.quality.domain.QualityDisposition.ApprovalResult;
import io.zz.wms.quality.domain.QualityDisposition.DispositionStatus;
import io.zz.wms.quality.domain.QualityDisposition.DispositionType;
import io.zz.wms.quality.domain.QualityTask;
import io.zz.wms.quality.domain.QualityTask.CloseType;
import io.zz.wms.quality.domain.QualityTask.TaskStatus;
import io.zz.wms.quality.processor.QualityFlowSupport;
import io.zz.wms.quality.processor.QualityProcessor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 处置执行：审批结果由上层流程回写，WMS 只落状态并执行库存动作。
 * <p>
 * APPROVE：
 * <ul>
 *     <li>RECHECK / SORT / REWORK：不改变冻结，处置置 EXECUTED，任务回 HOLD 等待再检验；</li>
 *     <li>CONCESSION / RETURN / SCRAP：按处置数量解冻（让步接收即放行；退货 / 报废由上层单据接手，
 *         WMS 侧只解除质检冻结），任务 CLOSED 并写 closeType。</li>
 * </ul>
 * REJECT：处置置 REJECTED，任务回 HOLD，允许重新申请处置。
 */
@Component
@RequiredArgsConstructor
public class ExecuteProcessor implements QualityProcessor {

    private final QualityFlowSupport flow;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        var operator = context.getOperator();
        var before = context.requireTask();
        Zssert.check(before.getStatus() == TaskStatus.DISPOSING, ResultCode.INVALID_PARAMS,
                "仅 DISPOSING 状态可执行处置，当前状态[{}]", before.getStatus());
        Zssert.checkNonNull(param.getApprovalResult(), ResultCode.INVALID_PARAMS, "审批结果不能为空");

        var disposition = flow.requireDisposition(before.getId(), param.getDispositionId());
        Zssert.check(disposition.getStatus() == DispositionStatus.PENDING, ResultCode.INVALID_PARAMS,
                "处置记录当前状态[{}]不可执行", disposition.getStatus());
        int version = flow.versionOf(before, param.getVersion());
        int dispositionVersion = flow.dispositionVersion(disposition, param.getDispositionVersion());

        if (param.getApprovalResult() == ApprovalResult.REJECT) {
            var rejected = flow.updateDisposition(disposition, dispositionVersion, operator, u -> u
                    .set(QualityDisposition::getStatus, DispositionStatus.REJECTED)
                    .set(QualityDisposition::getApprovalResult, ApprovalResult.REJECT)
                    .set(QualityDisposition::getApproverId, operator.getOperatorId())
                    .set(QualityDisposition::getApprover, operator.getOperatorName())
                    .set(QualityDisposition::getApproveTime, LocalDateTime.now())
                    .set(QualityDisposition::getApproveRemark, nullToEmpty(param.getApproveRemark())));
            var after = flow.updateTask(before, version, operator,
                    u -> u.set(QualityTask::getStatus, TaskStatus.HOLD));
            return ProcessResult.success(ActionDTO.builder()
                    .task(after).disposition(rejected).changes(List.of()).build());
        }

        DispositionType type = disposition.getType();
        boolean recheckNeeded = type == DispositionType.RECHECK || type == DispositionType.SORT
                || type == DispositionType.REWORK;
        StockProcessor.ChangeDTO change = null;
        TaskStatus status = recheckNeeded ? TaskStatus.HOLD : TaskStatus.CLOSED;
        CloseType closeType = recheckNeeded ? null : closeTypeOf(type);

        if (!recheckNeeded) {
            StockFreeze freeze = flow.requireFreeze(before.getFreezeId());
            BigDecimal qty = disposition.getQty() == null ? flow.remaining(freeze) : disposition.getQty();
            Zssert.check(qty.compareTo(flow.remaining(freeze)) <= 0, ResultCode.INVALID_PARAMS,
                    "处置数量超过冻结单剩余额度");
            change = flow.unfreezeStock(before, freeze, qty, param.getFreezeVersion(),
                    type.getDesc() + "：" + before.getCode(), param.getRemark(), operator);
            if (flow.remaining(freeze).subtract(qty).compareTo(BigDecimal.ZERO) > 0) {
                status = TaskStatus.HOLD;
                closeType = null;
            }
        }

        var executed = flow.updateDisposition(disposition, dispositionVersion, operator, u -> u
                .set(QualityDisposition::getStatus, DispositionStatus.EXECUTED)
                .set(QualityDisposition::getApprovalResult, ApprovalResult.APPROVE)
                .set(QualityDisposition::getApproverId, operator.getOperatorId())
                .set(QualityDisposition::getApprover, operator.getOperatorName())
                .set(QualityDisposition::getApproveTime, LocalDateTime.now())
                .set(QualityDisposition::getApproveRemark, nullToEmpty(param.getApproveRemark()))
                .set(QualityDisposition::getExecutorId, operator.getOperatorId())
                .set(QualityDisposition::getExecutor, operator.getOperatorName())
                .set(QualityDisposition::getExecuteTime, LocalDateTime.now())
                .set(QualityDisposition::getRelatedOrderNo, param.getRelatedOrderNo() == null
                        ? disposition.getRelatedOrderNo() : param.getRelatedOrderNo()));

        TaskStatus finalStatus = status;
        CloseType finalCloseType = status == TaskStatus.CLOSED ? closeType : null;
        var after = flow.updateTask(before, version, operator, u -> u
                .set(QualityTask::getStatus, finalStatus)
                .set(QualityTask::getCloseType, finalCloseType));
        return ProcessResult.success(ActionDTO.builder()
                .task(after).disposition(executed)
                .freeze(change == null ? null : change.getFreeze())
                .changes(change == null ? List.of() : List.of(change))
                .build());
    }

    private static CloseType closeTypeOf(DispositionType type) {
        return switch (type) {
            case CONCESSION -> CloseType.CONCESSION;
            case RETURN -> CloseType.RETURN;
            case SCRAP -> CloseType.SCRAP;
            default -> throw ResultCode.INVALID_PARAMS.toException("处置类型[{}]不支持直接结案", type);
        };
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    @Data
    public static class Param {
        Integer version;
        Long dispositionId;
        Integer dispositionVersion;
        /** 上层审批回写结果 */
        ApprovalResult approvalResult;
        String approveRemark;
        /** 执行时回填的关联上层单据号 */
        String relatedOrderNo;
        /** 冻结单期望版本，解冻时并发校验 */
        Integer freezeVersion;
        String remark;
    }
}
