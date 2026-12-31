package io.zz.wms.quality.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.core.domain.StockFreeze;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.quality.domain.QualityDisposition;
import io.zz.wms.quality.domain.QualityInspection;
import io.zz.wms.quality.domain.QualityInspection.InspectionType;
import io.zz.wms.quality.domain.QualityInspection.Result;
import io.zz.wms.quality.domain.QualityTask;
import io.zz.wms.quality.domain.QualityTask.CloseType;
import io.zz.wms.quality.domain.QualityTask.QualityResult;
import io.zz.wms.quality.domain.QualityTask.TaskStatus;
import io.zz.wms.quality.processor.QualityFlowSupport;
import io.zz.wms.quality.processor.QualityProcessor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * 再检验：针对已执行的复检 / 挑选 / 返工处置，追加新一轮检验记录。
 * <p>
 * 结论三种：PASS 解冻全部剩余冻结量并结案；PARTIAL 按本次合格数量部分解冻、余量继续冻结并回到 HOLD；
 * FAIL 不解冻、维持冻结并回到 HOLD（可再次发起处置）。复检不合格不再是死路，也不强制翻成 PASS。
 */
@Component
@RequiredArgsConstructor
public class RecheckProcessor implements QualityProcessor {

    private final QualityFlowSupport flow;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        var operator = context.getOperator();
        var before = context.requireTask();
        Zssert.check(before.getStatus() == TaskStatus.HOLD, ResultCode.INVALID_PARAMS,
                "仅 HOLD 状态可发起再检验，当前状态[{}]", before.getStatus());
        Zssert.checkNonNull(param.getResult(), ResultCode.INVALID_PARAMS, "检验结论不能为空");
        Zssert.checkNonNull(param.getDispositionId(), ResultCode.INVALID_PARAMS, "再检验必须关联处置记录");

        QualityDisposition disposition = flow.requireExecutedRecheck(before.getId(), param.getDispositionId());
        QualityInspection previous = flow.latestInspection(before.getId());
        Zssert.checkNonNull(previous, ResultCode.ENTITY_NOT_FOUND, "上一轮检验记录不存在");
        int round = previous.getRound() + 1;

        StockFreeze freeze = flow.requireFreeze(before.getFreezeId());
        BigDecimal remaining = flow.remaining(freeze);
        Zssert.check(remaining.compareTo(BigDecimal.ZERO) > 0, ResultCode.INVALID_PARAMS,
                "冻结单已全部解冻，无需再检验");

        int version = flow.versionOf(before, param.getVersion());
        Result result = param.getResult();
        BigDecimal failQty = param.getFailQty();
        BigDecimal passQty = param.getPassQty();
        if (result == Result.PASS) {
            passQty = remaining;
            failQty = BigDecimal.ZERO;
        } else {
            failQty = failQty == null ? remaining : failQty;
            passQty = passQty == null ? remaining.subtract(failQty) : passQty;
        }
        Zssert.check(flow.nvl(passQty).add(flow.nvl(failQty)).compareTo(remaining) == 0,
                ResultCode.INVALID_PARAMS, "合格数量与不合格数量之和必须等于当前剩余冻结量");
        Zssert.check(failQty.compareTo(BigDecimal.ZERO) == 0 || passQty.compareTo(BigDecimal.ZERO) >= 0,
                ResultCode.INVALID_PARAMS, "合格数量不能为负");

        StockProcessor.ChangeDTO change = null;
        TaskStatus status = TaskStatus.HOLD;
        CloseType closeType = null;
        QualityResult taskResult = result == Result.PARTIAL ? QualityResult.PARTIAL : QualityResult.FAIL;
        Long freezeId = freeze.getId();
        if (result == Result.PASS || (result == Result.PARTIAL && passQty.compareTo(BigDecimal.ZERO) > 0)) {
            change = flow.unfreezeStock(before, freeze,
                    result == Result.PASS ? remaining : passQty, param.getFreezeVersion(),
                    "质检" + inspectionTypeName(disposition.getType()) + (result == Result.PASS ? "合格" : "部分合格")
                            + "：" + before.getCode(),
                    param.getRemark(), operator);
            if (result == Result.PASS) {
                status = TaskStatus.CLOSED;
                closeType = closeTypeOf(disposition.getType());
                taskResult = QualityResult.PASS;
            }
        }

        TaskStatus finalStatus = status;
        CloseType finalCloseType = closeType;
        QualityResult finalTaskResult = taskResult;
        var after = flow.updateTask(before, version, operator, u -> u
                .set(QualityTask::getStatus, finalStatus)
                .set(QualityTask::getCloseType, finalCloseType)
                .set(QualityTask::getResult, finalTaskResult)
                .set(QualityTask::getRound, round)
                .set(QualityTask::getFreezeId, freezeId)
                .set(QualityTask::getInspectorId, operator.getOperatorId())
                .set(QualityTask::getInspector, operator.getOperatorName())
                .set(QualityTask::getInspectTime, java.time.LocalDateTime.now())
                .set(QualityTask::getRemark, param.getRemark() == null ? before.getRemark() : param.getRemark()));

        InspectionType type = inspectionTypeOf(disposition.getType());
        var inspection = flow.appendInspection(before, round, type, disposition.getId(), previous.getId(),
                result, remaining, param.getSampleQty(), passQty, failQty, freezeId,
                param.getBasis(), param.getDefectDesc(), param.getRemark(), operator);
        flow.updateDisposition(disposition, flow.dispositionVersion(disposition, null), operator,
                u -> u.set(QualityDisposition::getResultInspectionId, inspection.getId()));
        return ProcessResult.success(ActionDTO.builder()
                .task(after).inspection(inspection).disposition(disposition)
                .freeze(change == null ? null : change.getFreeze())
                .changes(change == null ? List.of() : List.of(change))
                .build());
    }

    private static InspectionType inspectionTypeOf(QualityDisposition.DispositionType type) {
        return switch (type) {
            case RECHECK -> InspectionType.RECHECK;
            case SORT -> InspectionType.SORT;
            case REWORK -> InspectionType.REWORK;
            default -> throw ResultCode.INVALID_PARAMS.toException("处置类型[{}]不支持再检验", type);
        };
    }

    private static String inspectionTypeName(QualityDisposition.DispositionType type) {
        return inspectionTypeOf(type).getDesc();
    }

    private static CloseType closeTypeOf(QualityDisposition.DispositionType type) {
        return switch (type) {
            case REWORK -> CloseType.REWORK_DONE;
            case SORT -> CloseType.SORT;
            default -> CloseType.PASS;
        };
    }

    @Data
    public static class Param {
        Integer version;
        /** 触发本轮再检验的已执行处置记录 id */
        Long dispositionId;
        Result result;
        BigDecimal passQty;
        BigDecimal failQty;
        BigDecimal sampleQty;
        /** 冻结单期望版本，解冻时并发校验 */
        Integer freezeVersion;
        String basis;
        String defectDesc;
        String remark;
    }
}
