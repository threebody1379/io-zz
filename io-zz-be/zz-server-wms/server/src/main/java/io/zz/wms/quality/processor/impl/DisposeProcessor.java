package io.zz.wms.quality.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.quality.domain.QualityDisposition;
import io.zz.wms.quality.domain.QualityInspection;
import io.zz.wms.quality.domain.QualityTask;
import io.zz.wms.quality.domain.QualityTask.TaskStatus;
import io.zz.wms.quality.processor.QualityFlowSupport;
import io.zz.wms.quality.processor.QualityProcessor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * 处置申请：HOLD → DISPOSING，追加一条 PENDING 处置记录（复检 / 让步 / 挑选 / 退货 / 报废 / 返工）。
 * <p>
 * 审批由上层流程驱动，WMS 只落申请与审批回写；本动作不产生库存变动。
 * 同一任务同时只允许一笔待执行处置，避免重复处置同一批冻结库存。
 */
@Component
@RequiredArgsConstructor
public class DisposeProcessor implements QualityProcessor {

    private final QualityFlowSupport flow;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        var operator = context.getOperator();
        var before = context.requireTask();
        Zssert.check(before.getStatus() == TaskStatus.HOLD, ResultCode.INVALID_PARAMS,
                "仅 HOLD 状态可申请处置，当前状态[{}]", before.getStatus());
        Zssert.checkNonNull(param.getType(), ResultCode.INVALID_PARAMS, "处置类型不能为空");
        Zssert.check(param.getQty() == null || param.getQty().compareTo(BigDecimal.ZERO) > 0,
                ResultCode.INVALID_PARAMS, "处置数量必须大于 0");

        QualityInspection inspection = flow.latestInspection(before.getId());
        Zssert.checkNonNull(inspection, ResultCode.ENTITY_NOT_FOUND, "检验记录不存在，无法申请处置");
        Zssert.check(inspection.getFailQty() != null && inspection.getFailQty().compareTo(BigDecimal.ZERO) > 0,
                ResultCode.INVALID_PARAMS, "最近一轮检验无不合格数量，无需处置");
        if (param.getQty() != null) {
            var freeze = flow.requireFreeze(before.getFreezeId());
            Zssert.check(param.getQty().compareTo(flow.remaining(freeze)) <= 0,
                    ResultCode.INVALID_PARAMS, "处置数量超过冻结单剩余额度");
        }

        int version = flow.versionOf(before, param.getVersion());
        var after = flow.updateTask(before, version, operator,
                u -> u.set(QualityTask::getStatus, TaskStatus.DISPOSING));
        var disposition = flow.appendDisposition(before, inspection.getId(), param.getType(), param.getQty(),
                param.getReason(), param.getRelatedOrderNo(), param.getRemark(), operator);
        return ProcessResult.success(ActionDTO.builder()
                .task(after).inspection(inspection).disposition(disposition)
                .changes(List.of()).build());
    }

    @Data
    public static class Param {
        Integer version;
        /** 处置类型：RECHECK / CONCESSION / SORT / RETURN / SCRAP / REWORK */
        QualityDisposition.DispositionType type;
        /** 处置数量，可空表示本轮全部不合格量 */
        BigDecimal qty;
        String reason;
        String relatedOrderNo;
        String remark;
    }
}
