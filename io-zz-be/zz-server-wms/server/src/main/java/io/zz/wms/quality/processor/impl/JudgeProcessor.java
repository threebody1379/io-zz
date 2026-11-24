package io.zz.wms.quality.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.StockFreezeMapper;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.domain.StockFreeze;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockFreezeService;
import io.zz.wms.core.service.StockService;
import io.zz.wms.quality.dao.QualityTaskMapper;
import io.zz.wms.quality.domain.QualityTask;
import io.zz.wms.quality.domain.QualityTask.QualityResult;
import io.zz.wms.quality.event.inner.QualityEventCode;
import io.zz.wms.quality.processor.QualityProcessor;
import io.zz.wms.quality.service.QualityTaskService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 质检判定：PENDING → PASS / FAIL；FAIL 先由 core 生成冻结单，复检 PASS 再按冻结单剩余量解冻。
 * <p>
 * 库存变更与任务 version CAS 同事务：任一失败整体回滚，任务上的 freezeId 只做追溯。
 */
@Component
@RequiredArgsConstructor
public class JudgeProcessor implements QualityProcessor {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final QualityTaskService qualityTaskService;
    private final QualityTaskMapper qualityTaskMapper;
    private final StockService stockService;
    private final StockFreezeMapper stockFreezeMapper;
    private final EventProducer eventProducer;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        QualityTaskService.QualityTaskDTO before = context.requireTask();
        Zssert.checkNonNull(param.getPassed(), ResultCode.INVALID_PARAMS, "质检结论不能为空");
        int version = versionOf(before, param.getVersion());

        StockProcessor.ChangeDTO change = null;
        QualityResult target;
        Long freezeId = before.getFreezeId();
        if (before.getResult() == QualityResult.PENDING || before.getResult() == null) {
            if (param.getPassed()) {
                target = QualityResult.PASS;
            } else {
                target = QualityResult.FAIL;
                Zssert.checkNonNull(before.getLpnId(), ResultCode.INVALID_PARAMS,
                        "任务未绑定 LPN，不支持冻结库存");
                Zssert.check(before.getCheckQty() != null && before.getCheckQty().compareTo(ZERO) > 0,
                        ResultCode.INVALID_PARAMS, "任务待检数量无效，不支持冻结库存");
                Map<String, Object> freezeParams = new HashMap<>();
                freezeParams.put("version", param.getLpnVersion());
                freezeParams.put("freezeQty", before.getCheckQty());
                freezeParams.put("sourceType", SourceType.QUALITY_TASK);
                freezeParams.put("sourceId", before.getId());
                freezeParams.put("reason", "质检不合格：" + before.getCode());
                freezeParams.put("relatedOrderNo", before.getCode());
                freezeParams.put("remark", param.getRemark());
                change = stockService.process(StockService.ProcessReq.builder()
                                .action(StockProcessor.Action.FREEZE)
                                .lpnId(before.getLpnId())
                                .params(freezeParams)
                                .operator(operator)
                                .build())
                        .data(StockProcessor.ChangeDTO.class);
                freezeId = change.getFreeze() == null ? null : change.getFreeze().getId();
                Zssert.checkNonNull(freezeId, ResultCode.INVALID_PARAMS, "冻结单创建失败");
            }
        } else if (before.getResult() == QualityResult.FAIL) {
            Zssert.check(param.getPassed(), ResultCode.INVALID_PARAMS,
                    "当前判定结果为不合格，仅支持复检合格");
            Zssert.checkNonNull(freezeId, ResultCode.INVALID_PARAMS, "任务未关联冻结单，不支持复检解冻");
            StockFreeze freeze = stockFreezeMapper.selectById(freezeId);
            Zssert.checkNonNull(freeze, ResultCode.ENTITY_NOT_FOUND, "冻结单不存在");
            BigDecimal remaining = nvl(freeze.getFreezeQty()).subtract(nvl(freeze.getReleasedQty()));
            Zssert.check(remaining.compareTo(ZERO) > 0, ResultCode.INVALID_PARAMS,
                    "冻结单已全部解冻，无需重复复检");
            Map<String, Object> unfreezeParams = new HashMap<>();
            unfreezeParams.put("freezeId", freezeId);
            unfreezeParams.put("qty", remaining);
            unfreezeParams.put("version", param.getFreezeVersion());
            unfreezeParams.put("sourceType", SourceType.QUALITY_TASK);
            unfreezeParams.put("sourceId", before.getId());
            unfreezeParams.put("reason", "质检复检合格：" + before.getCode());
            unfreezeParams.put("remark", param.getRemark());
            change = stockService.process(StockService.ProcessReq.builder()
                            .action(StockProcessor.Action.UNFREEZE)
                            .params(unfreezeParams)
                            .operator(operator)
                            .build())
                    .data(StockProcessor.ChangeDTO.class);
            target = QualityResult.PASS;
        } else {
            throw ResultCode.INVALID_PARAMS.toException("当前判定结果[{}]不允许再次判定", before.getResult());
        }

        QualityTaskService.QualityTaskDTO after = updateResult(before, version, target, freezeId,
                operator, param.getRemark());
        publish(before, after, operator);
        return ProcessResult.success(ActionDTO.builder()
                .task(after)
                .freeze(change == null ? null : change.getFreeze())
                .changes(change == null ? List.of() : List.of(change))
                .build());
    }

    private int versionOf(QualityTaskService.QualityTaskDTO task, Integer expected) {
        Integer current = task.getVersion();
        Zssert.checkNonNull(current, ResultCode.INVALID_PARAMS, "数据缺少版本号，请刷新后重试");
        if (expected != null) {
            Zssert.check(Objects.equals(current, expected), ResultCode.INVALID_PARAMS,
                    "质检任务已被他人修改，请刷新后重试");
        }
        return current;
    }

    private QualityTaskService.QualityTaskDTO updateResult(QualityTaskService.QualityTaskDTO before,
                                                           int version, QualityResult result, Long freezeId,
                                                           WebOperator operator, String remark) {
        int updated = qualityTaskMapper.update(Wrappers.<QualityTask>lambdaUpdate()
                .eq(QualityTask::getId, before.getId())
                .eq(QualityTask::getVersion, version)
                .set(QualityTask::getResult, result)
                .set(QualityTask::getFreezeId, freezeId)
                .set(QualityTask::getInspectorId, operator.getOperatorId())
                .set(QualityTask::getInspector, operator.getOperatorName())
                .set(QualityTask::getInspectTime, LocalDateTime.now())
                .set(QualityTask::getRemark, remark == null ? before.getRemark() : remark)
                .set(QualityTask::getVersion, version + 1)
                .set(QualityTask::getModifier, operator.getOperatorName())
                .set(QualityTask::getModifierId, operator.getOperatorId()));
        Zssert.check(updated == 1, ResultCode.INVALID_PARAMS, "质检任务已被他人修改，请刷新后重试");
        return qualityTaskService.list(QualityTaskService.ListReq.builder().id(before.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
    }

    private void publish(QualityTaskService.QualityTaskDTO before,
                         QualityTaskService.QualityTaskDTO after, WebOperator operator) {
        eventProducer.send(QualityEventCode.QUALITY_TASK_UPSERTED, CoreUpsertedPayload.builder()
                .refType(Log.RefType.QUALITY_TASK.name())
                .refId(after.getId())
                .newValue(after)
                .oldValue(before)
                .operator(operator)
                .build());
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    @Data
    public static class Param {
        /** 质检任务期望版本 */
        Integer version;
        /** true = 合格；false = 不合格（已有不合格记录时该动作表示复检） */
        Boolean passed;
        /** LPN 期望版本，用于不合格冻结时并发校验 */
        Integer lpnVersion;
        /** 冻结单期望版本，用于复检合格解冻时并发校验 */
        Integer freezeVersion;
        String remark;
    }
}
