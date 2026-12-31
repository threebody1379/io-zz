package io.zz.wms.outbound.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.cloud.SeqnoClient;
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
import io.zz.wms.outbound.domain.PickTask.PickStatus;
import io.zz.wms.outbound.processor.OutboundProcessor;
import io.zz.wms.outbound.service.OutboundService;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Objects;

/** 拣货：在已锁定的拣货任务上推进作业进度，拣完生成复核任务；本动作不改库存。 */
@Component("outboundPickProcessor")
public class PickProcessor extends AbstractOutboundProcessor {

    private final SeqnoClient seqnoClient;

    public PickProcessor(OutboundService outboundService, OutboundOrderMapper outboundOrderMapper,
                         OutboundItemMapper outboundItemMapper, PickTaskMapper pickTaskMapper,
                         CheckTaskMapper checkTaskMapper, StockRecordMapper stockRecordMapper,
                         EventProducer eventProducer, SeqnoClient seqnoClient) {
        super(outboundService, outboundOrderMapper, outboundItemMapper, pickTaskMapper,
                checkTaskMapper, stockRecordMapper, eventProducer);
        this.seqnoClient = seqnoClient;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        OutboundService.OutboundOrderDTO before = context.requireOrder();
        Zssert.check(before.getStatus() == OutboundStatus.ALLOCATED
                        || before.getStatus() == OutboundStatus.PICKING,
                ResultCode.INVALID_PARAMS, "当前状态[{}]不允许拣货", before.getStatus());

        PickTask task = requirePickTask(before.getId(), param.getTaskId());
        Zssert.check(task.getStatus() == PickStatus.PENDING || task.getStatus() == PickStatus.PICKING,
                ResultCode.INVALID_PARAMS, "拣货任务状态[{}]不允许拣货", task.getStatus());
        if (param.getTaskVersion() != null) {
            Zssert.check(Objects.equals(task.getVersion(), param.getTaskVersion()), ResultCode.INVALID_PARAMS,
                    "拣货任务已被他人修改，请刷新后重试");
        }

        BigDecimal remaining = nvl(task.getPickQty()).subtract(nvl(task.getPickedQty()));
        BigDecimal qty = param.getQty() == null ? remaining : param.getQty();
        Zssert.checkNonNull(qty, ResultCode.INVALID_PARAMS, "拣货数量不能为空");
        Zssert.check(qty.compareTo(ZERO) > 0, ResultCode.INVALID_PARAMS, "拣货数量必须大于 0");
        Zssert.check(qty.compareTo(remaining) <= 0, ResultCode.INVALID_PARAMS, "拣货数量超过任务剩余量");

        OutboundItem item = requireItem(before.getId(), task.getOutboundItemId());
        Zssert.check(nvl(item.getPickedQty()).add(qty).compareTo(nvl(item.getPlanQty())) <= 0,
                ResultCode.INVALID_PARAMS, "累计拣出不能超过计划量");

        BigDecimal picked = nvl(task.getPickedQty()).add(qty);
        PickStatus target = picked.compareTo(nvl(task.getPickQty())) >= 0 ? PickStatus.PICKED : PickStatus.PICKING;
        int taskVersion = task.getVersion() == null ? 0 : task.getVersion();
        int updated = pickTaskMapper.update(Wrappers.<PickTask>lambdaUpdate()
                .eq(PickTask::getId, task.getId())
                .eq(PickTask::getOutboundOrderId, before.getId())
                .eq(PickTask::getVersion, taskVersion)
                .set(PickTask::getPickedQty, picked)
                .set(PickTask::getStatus, target)
                .set(PickTask::getOperator, operator.getOperatorName())
                .set(PickTask::getVersion, taskVersion + 1)
                .set(PickTask::getModifier, operator.getOperatorName())
                .set(PickTask::getModifierId, operator.getOperatorId())
                .set(PickTask::getRemark, param.getRemark() == null ? "" : param.getRemark()));
        Zssert.check(updated > 0, ResultCode.INVALID_PARAMS, "拣货任务已被他人修改，请刷新后重试");

        CheckTask checkTask = null;
        if (target == PickStatus.PICKED) {
            checkTask = createCheckTask(before, task, operator);
        }
        addItemProgress(item, qty, ZERO, operator);

        OutboundService.OutboundOrderDTO after = before;
        if (before.getStatus() == OutboundStatus.ALLOCATED) {
            after = changeStatusAndReload(before, OutboundStatus.PICKING, operator);
            publishStatus(before, after, operator);
        }
        return ProcessResult.success(OutboundProcessor.ActionDTO.builder()
                .order(after)
                .pickTask(pickTaskMapper.selectById(task.getId()))
                .checkTask(checkTask)
                .build());
    }

    /** 拣货完成才生成复核任务：一张复核任务对应一张拣货任务的全部应拣量。 */
    private CheckTask createCheckTask(OutboundService.OutboundOrderDTO order,
                                      PickTask task, WebOperator operator) {
        CheckTask checkTask = CheckTask.builder()
                .code(seqnoClient.next(CheckTask.SEQNO_SCENE))
                .sourceType("PICK_TASK")
                .sourceId(task.getId())
                .outboundOrderId(order.getId())
                .warehouseId(task.getWarehouseId())
                .warehouseName(task.getWarehouseName())
                .lpnId(task.getLpnId())
                .lpnCode(task.getLpnCode())
                .skuId(task.getSkuId())
                .skuCode(task.getSkuCode())
                .skuName(task.getSkuName())
                .checkQty(task.getPickQty())
                .checkedQty(ZERO)
                .status(CheckTaskStatus.PENDING)
                .operator("")
                .remark("拣货完成生成")
                .version(0)
                .creator(operator.getOperatorName())
                .creatorId(operator.getOperatorId())
                .modifier(operator.getOperatorName())
                .modifierId(operator.getOperatorId())
                .build();
        checkTaskMapper.insert(checkTask);
        return checkTask;
    }

    @Data
    public static class Param {
        Long taskId;
        /** 不传表示拣完该任务剩余量 */
        BigDecimal qty;
        Integer taskVersion;
        String remark;
    }
}
