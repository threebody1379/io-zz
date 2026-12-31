package io.zz.wms.quality.processor;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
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
import io.zz.wms.core.service.StockService;
import io.zz.wms.quality.dao.QualityDispositionMapper;
import io.zz.wms.quality.dao.QualityInspectionMapper;
import io.zz.wms.quality.dao.QualityTaskMapper;
import io.zz.wms.quality.domain.QualityDisposition;
import io.zz.wms.quality.domain.QualityInspection;
import io.zz.wms.quality.domain.QualityInspection.InspectionType;
import io.zz.wms.quality.domain.QualityInspection.Result;
import io.zz.wms.quality.domain.QualityTask;
import io.zz.wms.quality.event.inner.QualityEventCode;
import io.zz.wms.quality.service.QualityTaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * 质检流程公共支撑：任务 CAS 推进、检验 / 处置记录追加、库存冻结解冻、字段级变更事件。
 * <p>
 * 所有方法在 {@link QualityTaskService#process} 的同一事务内被调用；任一失败由入口整体回滚。
 * 检验记录 append-only，只允许 insert；处置记录可回写状态，每次更新带 version CAS。
 */
@Component
@RequiredArgsConstructor
public class QualityFlowSupport {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final QualityTaskMapper qualityTaskMapper;
    private final QualityInspectionMapper qualityInspectionMapper;
    private final QualityDispositionMapper qualityDispositionMapper;
    private final StockService stockService;
    private final StockFreezeMapper stockFreezeMapper;
    private final EventProducer eventProducer;
    private final QualityTaskService qualityTaskService;

    public int versionOf(QualityTaskService.QualityTaskDTO task, Integer expected) {
        Integer current = task.getVersion();
        Zssert.checkNonNull(current, ResultCode.INVALID_PARAMS, "数据缺少版本号，请刷新后重试");
        if (expected != null) {
            Zssert.check(Objects.equals(current, expected), ResultCode.INVALID_PARAMS,
                    "质检任务已被他人修改，请刷新后重试");
        }
        return current;
    }

    /** 按期望版本推进任务字段，version CAS；返回推进后的任务（重查装配）。 */
    public QualityTaskService.QualityTaskDTO updateTask(QualityTaskService.QualityTaskDTO before, int version,
                                                         WebOperator operator,
                                                         Consumer<LambdaUpdateWrapper<QualityTask>> fields) {
        LambdaUpdateWrapper<QualityTask> updater = Wrappers.<QualityTask>lambdaUpdate()
                .eq(QualityTask::getId, before.getId())
                .eq(QualityTask::getVersion, version)
                .set(QualityTask::getVersion, version + 1)
                .set(QualityTask::getModifier, operator.getOperatorName())
                .set(QualityTask::getModifierId, operator.getOperatorId());
        fields.accept(updater);
        Zssert.check(qualityTaskMapper.update(updater) == 1, ResultCode.INVALID_PARAMS,
                "质检任务已被他人修改，请刷新后重试");
        QualityTaskService.QualityTaskDTO after = reload(before.getId());
        publish(before, after, operator);
        return after;
    }

    /** 只发事件不推进任务（用于任务无字段变化但状态语义改变的场景）。 */
    public void publish(QualityTaskService.QualityTaskDTO before,
                        QualityTaskService.QualityTaskDTO after, WebOperator operator) {
        eventProducer.send(QualityEventCode.QUALITY_TASK_UPSERTED, CoreUpsertedPayload.builder()
                .refType(Log.RefType.QUALITY_TASK.name())
                .refId(after.getId())
                .newValue(after)
                .oldValue(before)
                .operator(operator)
                .build());
    }

    public QualityTaskService.QualityTaskDTO reload(Long taskId) {
        return qualityTaskService.list(QualityTaskService.ListReq.builder().id(taskId).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
    }

    /** 追加一轮检验记录（append-only），返回写入后的记录。 */
    public QualityInspection appendInspection(QualityTaskService.QualityTaskDTO task, int round,
                                              InspectionType type, Long dispositionId, Long predecessorId,
                                              Result result, BigDecimal checkQty, BigDecimal sampleQty,
                                              BigDecimal passQty, BigDecimal failQty, Long freezeId,
                                              String basis, String defectDesc, String remark,
                                              WebOperator operator) {
        QualityInspection inspection = QualityInspection.builder()
                .taskId(task.getId())
                .round(round)
                .type(type)
                .dispositionId(dispositionId)
                .predecessorId(predecessorId)
                .result(result)
                .checkQty(checkQty)
                .sampleQty(sampleQty)
                .passQty(nvl(passQty))
                .failQty(nvl(failQty))
                .freezeId(freezeId)
                .basis(basis == null ? "" : basis)
                .defectDesc(defectDesc == null ? "" : defectDesc)
                .inspectorId(operator.getOperatorId())
                .inspector(operator.getOperatorName())
                .inspectTime(LocalDateTime.now())
                .remark(remark == null ? "" : remark)
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .build();
        qualityInspectionMapper.insert(inspection);
        return inspection;
    }

    /** 追加一条处置记录（PENDING 待审批）。 */
    public QualityDisposition appendDisposition(QualityTaskService.QualityTaskDTO task, Long inspectionId,
                                                QualityDisposition.DispositionType type, BigDecimal qty,
                                                String reason, String relatedOrderNo, String remark,
                                                WebOperator operator) {
        QualityDisposition disposition = QualityDisposition.builder()
                .taskId(task.getId())
                .inspectionId(inspectionId)
                .type(type)
                .status(QualityDisposition.DispositionStatus.PENDING)
                .qty(qty)
                .reason(reason == null ? "" : reason)
                .relatedOrderNo(relatedOrderNo == null ? "" : relatedOrderNo)
                .applicantId(operator.getOperatorId())
                .applicant(operator.getOperatorName())
                .applyTime(LocalDateTime.now())
                .remark(remark == null ? "" : remark)
                .version(0)
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .modifierId(operator.getOperatorId())
                .modifier(operator.getOperatorName())
                .build();
        qualityDispositionMapper.insert(disposition);
        return disposition;
    }

    /** 按 id + 期望版本推进处置记录，返回推进后的记录。 */
    public QualityDisposition updateDisposition(QualityDisposition before, int version, WebOperator operator,
                                                Consumer<LambdaUpdateWrapper<QualityDisposition>> fields) {
        LambdaUpdateWrapper<QualityDisposition> updater = Wrappers.<QualityDisposition>lambdaUpdate()
                .eq(QualityDisposition::getId, before.getId())
                .eq(QualityDisposition::getVersion, version)
                .set(QualityDisposition::getVersion, version + 1)
                .set(QualityDisposition::getModifier, operator.getOperatorName())
                .set(QualityDisposition::getModifierId, operator.getOperatorId());
        fields.accept(updater);
        Zssert.check(qualityDispositionMapper.update(updater) == 1, ResultCode.INVALID_PARAMS,
                "处置记录已被他人修改，请刷新后重试");
        return qualityDispositionMapper.selectById(before.getId());
    }

    /** 处置记录必须由本任务持有（无 tenant_id，防越权）。 */
    public QualityDisposition requireDisposition(Long taskId, Long dispositionId) {
        Zssert.checkNonNull(dispositionId, ResultCode.INVALID_PARAMS, "处置记录 id 不能为空");
        QualityDisposition disposition = qualityDispositionMapper.selectById(dispositionId);
        Zssert.checkNonNull(disposition, ResultCode.ENTITY_NOT_FOUND, "处置记录不存在");
        Zssert.check(Objects.equals(disposition.getTaskId(), taskId), ResultCode.INVALID_PARAMS,
                "处置记录不属于当前质检任务");
        return disposition;
    }

    public QualityInspection requireInspection(Long taskId, Long inspectionId) {
        Zssert.checkNonNull(inspectionId, ResultCode.INVALID_PARAMS, "检验记录 id 不能为空");
        QualityInspection inspection = qualityInspectionMapper.selectById(inspectionId);
        Zssert.checkNonNull(inspection, ResultCode.ENTITY_NOT_FOUND, "检验记录不存在");
        Zssert.check(Objects.equals(inspection.getTaskId(), taskId), ResultCode.INVALID_PARAMS,
                "检验记录不属于当前质检任务");
        return inspection;
    }

    /** 最新一轮检验记录（按 round 倒序），可为空。 */
    public QualityInspection latestInspection(Long taskId) {
        List<QualityInspection> list = qualityInspectionMapper.selectList(
                Wrappers.<QualityInspection>lambdaQuery()
                        .eq(QualityInspection::getTaskId, taskId)
                        .orderByDesc(QualityInspection::getRound)
                        .last("limit 1"));
        return list.isEmpty() ? null : list.getFirst();
    }

    /** 按检验类型查找已执行且尚未产生新检验的处置记录，用于新一轮检验的合法性校验。 */
    public QualityDisposition requireExecutedRecheck(Long taskId, Long dispositionId) {
        QualityDisposition disposition = requireDisposition(taskId, dispositionId);
        Zssert.check(disposition.getStatus() == QualityDisposition.DispositionStatus.EXECUTED,
                ResultCode.INVALID_PARAMS, "处置记录尚未执行，不能发起新一轮检验");
        Zssert.check(disposition.getType() == QualityDisposition.DispositionType.RECHECK
                        || disposition.getType() == QualityDisposition.DispositionType.SORT
                        || disposition.getType() == QualityDisposition.DispositionType.REWORK,
                ResultCode.INVALID_PARAMS, "当前处置类型不支持再检验");
        Zssert.check(disposition.getResultInspectionId() == null, ResultCode.INVALID_PARAMS,
                "该处置已产生新一轮检验，请勿重复发起");
        return disposition;
    }

    public StockFreeze requireFreeze(Long freezeId) {
        Zssert.checkNonNull(freezeId, ResultCode.INVALID_PARAMS, "任务未关联冻结单，不能执行库存解冻");
        StockFreeze freeze = stockFreezeMapper.selectById(freezeId);
        Zssert.checkNonNull(freeze, ResultCode.ENTITY_NOT_FOUND, "冻结单不存在");
        return freeze;
    }

    public BigDecimal remaining(StockFreeze freeze) {
        return nvl(freeze.getFreezeQty()).subtract(nvl(freeze.getReleasedQty()));
    }

    /** 冻结：按检验不合格量冻结 LPN 可用库存。 */
    public StockProcessor.ChangeDTO freezeStock(QualityTaskService.QualityTaskDTO task, BigDecimal qty,
                                                 Integer lpnVersion, String reason, String remark,
                                                 WebOperator operator) {
        Zssert.checkNonNull(task.getLpnId(), ResultCode.INVALID_PARAMS, "任务未绑定 LPN，不支持冻结库存");
        Zssert.check(qty != null && qty.compareTo(ZERO) > 0, ResultCode.INVALID_PARAMS, "冻结数量必须大于 0");
        Map<String, Object> params = new HashMap<>();
        params.put("version", lpnVersion);
        params.put("freezeQty", qty);
        params.put("sourceType", SourceType.QUALITY_TASK);
        params.put("sourceId", task.getId());
        params.put("reason", reason);
        params.put("relatedOrderNo", task.getCode());
        params.put("remark", remark);
        return stockService.process(StockService.ProcessReq.builder()
                        .action(StockProcessor.Action.FREEZE)
                        .lpnId(task.getLpnId())
                        .params(params)
                        .operator(operator)
                        .build())
                .data(StockProcessor.ChangeDTO.class);
    }

    /** 解冻：按冻结单剩余额度内解冻，qty 为 null 时取全部剩余。 */
    public StockProcessor.ChangeDTO unfreezeStock(QualityTaskService.QualityTaskDTO task, StockFreeze freeze,
                                                   BigDecimal qty, Integer freezeVersion, String reason,
                                                   String remark, WebOperator operator) {
        BigDecimal amount = qty == null ? remaining(freeze) : qty;
        Zssert.check(amount.compareTo(ZERO) > 0, ResultCode.INVALID_PARAMS, "解冻数量必须大于 0");
        Zssert.check(amount.compareTo(remaining(freeze)) <= 0, ResultCode.INVALID_PARAMS,
                "解冻数量超过冻结单剩余额度");
        Map<String, Object> params = new HashMap<>();
        params.put("freezeId", freeze.getId());
        params.put("qty", amount);
        params.put("version", freezeVersion);
        params.put("sourceType", SourceType.QUALITY_TASK);
        params.put("sourceId", task.getId());
        params.put("sourceItemId", task.getFreezeId());
        params.put("reason", reason);
        params.put("remark", remark);
        return stockService.process(StockService.ProcessReq.builder()
                        .action(StockProcessor.Action.UNFREEZE)
                        .params(params)
                        .operator(operator)
                        .build())
                .data(StockProcessor.ChangeDTO.class);
    }

    public int dispositionVersion(QualityDisposition disposition, Integer expected) {
        Integer current = disposition.getVersion();
        Zssert.checkNonNull(current, ResultCode.INVALID_PARAMS, "处置记录缺少版本号，请刷新后重试");
        if (expected != null) {
            Zssert.check(Objects.equals(current, expected), ResultCode.INVALID_PARAMS,
                    "处置记录已被他人修改，请刷新后重试");
        }
        return current;
    }

    public static BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }
}
