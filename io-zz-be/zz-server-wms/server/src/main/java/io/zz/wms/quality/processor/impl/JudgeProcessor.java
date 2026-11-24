package io.zz.wms.quality.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.core.processor.StockProcessor;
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
 * 初检判定：PENDING → PASS（结案放行）或 FAIL / PARTIAL（冻结不合格量，进入 HOLD 待处置）。
 * <p>
 * 判定结论、合格 / 不合格数量写一条 append-only 检验记录（round=1），任务只保留快照。
 * 冻结与任务推进同事务，任一失败整体回滚。
 */
@Component
@RequiredArgsConstructor
public class JudgeProcessor implements QualityProcessor {

    private final QualityFlowSupport flow;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        var operator = context.getOperator();
        var before = context.requireTask();
        Zssert.check(before.getStatus() == TaskStatus.PENDING, ResultCode.INVALID_PARAMS,
                "当前状态[{}]不允许初检判定", before.getStatus());
        Zssert.checkNonNull(param.getResult(), ResultCode.INVALID_PARAMS, "检验结论不能为空");

        int version = flow.versionOf(before, param.getVersion());
        Result result = param.getResult();
        BigDecimal checkQty = before.getCheckQty();
        BigDecimal passQty = param.getPassQty();
        BigDecimal failQty = param.getFailQty();
        if (result == Result.PASS) {
            passQty = checkQty;
            failQty = BigDecimal.ZERO;
        } else {
            failQty = failQty == null ? checkQty : failQty;
            passQty = passQty == null ? checkQty.subtract(failQty) : passQty;
        }
        Zssert.check(flow.nvl(passQty).add(flow.nvl(failQty)).compareTo(flow.nvl(checkQty)) == 0,
                ResultCode.INVALID_PARAMS, "合格数量与不合格数量之和必须等于送检数量");
        Zssert.check(result == Result.PASS || failQty.compareTo(BigDecimal.ZERO) > 0,
                ResultCode.INVALID_PARAMS, "不合格结论的不合格数量必须大于 0");

        StockProcessor.ChangeDTO change = null;
        Long freezeId = null;
        TaskStatus status = TaskStatus.CLOSED;
        CloseType closeType = CloseType.PASS;
        QualityResult taskResult = QualityResult.PASS;
        if (result != Result.PASS) {
            change = flow.freezeStock(before, failQty, param.getLpnVersion(),
                    "质检" + (result == Result.PARTIAL ? "部分不合格：" : "不合格：") + before.getCode(),
                    param.getRemark(), operator);
            Zssert.checkNonNull(change.getFreeze(), ResultCode.INVALID_PARAMS, "冻结单创建失败");
            freezeId = change.getFreeze().getId();
            status = TaskStatus.HOLD;
            closeType = null;
            taskResult = result == Result.PARTIAL ? QualityResult.PARTIAL : QualityResult.FAIL;
        }

        TaskStatus finalStatus = status;
        CloseType finalCloseType = closeType;
        QualityResult finalTaskResult = taskResult;
        Long finalFreezeId = freezeId;
        var after = flow.updateTask(before, version, operator, u -> u
                .set(QualityTask::getStatus, finalStatus)
                .set(QualityTask::getCloseType, finalCloseType)
                .set(QualityTask::getResult, finalTaskResult)
                .set(QualityTask::getRound, 1)
                .set(QualityTask::getFreezeId, finalFreezeId)
                .set(QualityTask::getInspectorId, operator.getOperatorId())
                .set(QualityTask::getInspector, operator.getOperatorName())
                .set(QualityTask::getInspectTime, java.time.LocalDateTime.now())
                .set(QualityTask::getRemark, param.getRemark() == null ? before.getRemark() : param.getRemark()));

        var inspection = flow.appendInspection(before, 1, InspectionType.INITIAL, null, null,
                result, checkQty, param.getSampleQty(), passQty, failQty, freezeId,
                param.getBasis(), param.getDefectDesc(), param.getRemark(), operator);
        return ProcessResult.success(ActionDTO.builder()
                .task(after).inspection(inspection)
                .freeze(change == null ? null : change.getFreeze())
                .changes(change == null ? List.of() : List.of(change))
                .build());
    }

    @Data
    public static class Param {
        Integer version;
        /** 检验结论：PASS / FAIL / PARTIAL */
        Result result;
        BigDecimal passQty;
        BigDecimal failQty;
        BigDecimal sampleQty;
        /** LPN 期望版本，FAIL / PARTIAL 冻结时使用 */
        Integer lpnVersion;
        String basis;
        String defectDesc;
        String remark;
    }
}
