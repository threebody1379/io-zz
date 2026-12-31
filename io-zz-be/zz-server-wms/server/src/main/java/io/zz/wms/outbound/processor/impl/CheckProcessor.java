package io.zz.wms.outbound.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.outbound.dao.CheckTaskMapper;
import io.zz.wms.outbound.dao.OutboundItemMapper;
import io.zz.wms.outbound.dao.OutboundOrderMapper;
import io.zz.wms.outbound.dao.PickTaskMapper;
import io.zz.wms.outbound.domain.CheckTask;
import io.zz.wms.outbound.domain.CheckTask.CheckTaskStatus;
import io.zz.wms.outbound.domain.OutboundItem;
import io.zz.wms.outbound.domain.OutboundOrder.OutboundStatus;
import io.zz.wms.outbound.domain.PickTask;
import io.zz.wms.outbound.processor.OutboundProcessor;
import io.zz.wms.outbound.service.OutboundService;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Objects;

/** 复核：推进复核任务与明细进度，全部复核通过后推进单据到 CHECKED；本动作不改库存。 */
@Component("outboundCheckProcessor")
public class CheckProcessor extends AbstractOutboundProcessor {

    public CheckProcessor(OutboundService outboundService, OutboundOrderMapper outboundOrderMapper,
                          OutboundItemMapper outboundItemMapper, PickTaskMapper pickTaskMapper,
                          CheckTaskMapper checkTaskMapper, StockRecordMapper stockRecordMapper,
                          EventProducer eventProducer) {
        super(outboundService, outboundOrderMapper, outboundItemMapper, pickTaskMapper,
                checkTaskMapper, stockRecordMapper, eventProducer);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        OutboundService.OutboundOrderDTO before = context.requireOrder();
        Zssert.check(before.getStatus() == OutboundStatus.PICKING, ResultCode.INVALID_PARAMS,
                "当前状态[{}]不允许复核", before.getStatus());

        CheckTask task = requireCheckTask(before.getId(), param.getTaskId());
        Zssert.check(task.getStatus() == CheckTaskStatus.PENDING || task.getStatus() == CheckTaskStatus.CHECKING
                        || task.getStatus() == CheckTaskStatus.FAILED,
                ResultCode.INVALID_PARAMS, "复核任务状态[{}]不允许复核", task.getStatus());
        if (param.getTaskVersion() != null) {
            Zssert.check(Objects.equals(task.getVersion(), param.getTaskVersion()), ResultCode.INVALID_PARAMS,
                    "复核任务已被他人修改，请刷新后重试");
        }
        int taskVersion = task.getVersion() == null ? 0 : task.getVersion();

        if (Boolean.FALSE.equals(param.getPassed())) {
            updateTask(task, taskVersion, nvl(task.getCheckedQty()), CheckTaskStatus.FAILED, operator, param.getRemark());
            return ProcessResult.success(OutboundProcessor.ActionDTO.builder()
                    .order(before).checkTask(checkTaskMapper.selectById(task.getId())).build());
        }

        BigDecimal remaining = nvl(task.getCheckQty()).subtract(nvl(task.getCheckedQty()));
        BigDecimal qty = param.getQty() == null ? remaining : param.getQty();
        Zssert.checkNonNull(qty, ResultCode.INVALID_PARAMS, "复核数量不能为空");
        Zssert.check(qty.compareTo(ZERO) > 0, ResultCode.INVALID_PARAMS, "复核数量必须大于 0");
        Zssert.check(qty.compareTo(remaining) <= 0, ResultCode.INVALID_PARAMS, "复核数量超过任务剩余量");

        Zssert.check("PICK_TASK".equals(task.getSourceType()), ResultCode.INVALID_PARAMS,
                "复核任务来源类型[{}]不支持", task.getSourceType());
        PickTask pickTask = pickTaskMapper.selectById(task.getSourceId());
        Zssert.checkNonNull(pickTask, ResultCode.ENTITY_NOT_FOUND, "复核任务关联的拣货任务不存在");
        OutboundItem item = requireItem(before.getId(), pickTask.getOutboundItemId());
        Zssert.check(nvl(item.getCheckedQty()).add(qty).compareTo(nvl(item.getPlanQty())) <= 0,
                ResultCode.INVALID_PARAMS, "累计复核通过不能超过计划量");

        BigDecimal checked = nvl(task.getCheckedQty()).add(qty);
        CheckTaskStatus target = checked.compareTo(nvl(task.getCheckQty())) >= 0
                ? CheckTaskStatus.PASSED : CheckTaskStatus.CHECKING;
        updateTask(task, taskVersion, checked, target, operator, param.getRemark());
        addItemProgress(item, ZERO, qty, operator);

        OutboundService.OutboundOrderDTO after = before;
        if (allPicked(before.getId()) && allChecked(before.getId())) {
            after = changeStatusAndReload(before, OutboundStatus.CHECKED, operator);
            publishStatus(before, after, operator);
        }
        return ProcessResult.success(OutboundProcessor.ActionDTO.builder()
                .order(after).checkTask(checkTaskMapper.selectById(task.getId())).build());
    }

    private void updateTask(CheckTask task, Integer version, BigDecimal checked,
                            CheckTaskStatus status, WebOperator operator, String remark) {
        int updated = checkTaskMapper.update(Wrappers.<CheckTask>lambdaUpdate()
                .eq(CheckTask::getId, task.getId())
                .eq(CheckTask::getOutboundOrderId, task.getOutboundOrderId())
                .eq(CheckTask::getVersion, version)
                .set(CheckTask::getCheckedQty, checked)
                .set(CheckTask::getStatus, status)
                .set(CheckTask::getOperator, operator.getOperatorName())
                .set(CheckTask::getVersion, version + 1)
                .set(CheckTask::getModifier, operator.getOperatorName())
                .set(CheckTask::getModifierId, operator.getOperatorId())
                .set(CheckTask::getRemark, remark == null ? "" : remark));
        Zssert.check(updated > 0, ResultCode.INVALID_PARAMS, "复核任务已被他人修改，请刷新后重试");
    }

    @Data
    public static class Param {
        Long taskId;
        /** 不传表示复核完该任务剩余量 */
        BigDecimal qty;
        Integer taskVersion;
        /** 不传视为通过；false 记录复核不通过，不发库存流水 */
        Boolean passed;
        String remark;
    }
}
