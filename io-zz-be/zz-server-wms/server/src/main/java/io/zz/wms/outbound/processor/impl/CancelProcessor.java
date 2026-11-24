package io.zz.wms.outbound.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockService;
import io.zz.wms.outbound.dao.CheckTaskMapper;
import io.zz.wms.outbound.dao.OutboundItemMapper;
import io.zz.wms.outbound.dao.OutboundOrderMapper;
import io.zz.wms.outbound.dao.PickTaskMapper;
import io.zz.wms.outbound.domain.OutboundOrder.OutboundStatus;
import io.zz.wms.outbound.domain.PickTask;
import io.zz.wms.outbound.domain.PickTask.PickStatus;
import io.zz.wms.outbound.processor.OutboundProcessor;
import io.zz.wms.outbound.service.OutboundService;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 取消：未开始拣货的单据可取消；已分配的锁定库存逐笔 ORDER_RELEASE 释放，并作废拣货任务。 */
@Component("outboundCancelProcessor")
public class CancelProcessor extends AbstractOutboundProcessor {

    private final StockService stockService;

    public CancelProcessor(OutboundService outboundService, OutboundOrderMapper outboundOrderMapper,
                           OutboundItemMapper outboundItemMapper, PickTaskMapper pickTaskMapper,
                           CheckTaskMapper checkTaskMapper, StockRecordMapper stockRecordMapper,
                           EventProducer eventProducer, StockService stockService) {
        super(outboundService, outboundOrderMapper, outboundItemMapper, pickTaskMapper,
                checkTaskMapper, stockRecordMapper, eventProducer);
        this.stockService = stockService;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        OutboundService.OutboundOrderDTO before = context.requireOrder();
        checkVersion(before, param.getVersion());
        Zssert.check(before.getStatus() == OutboundStatus.CREATED || before.getStatus() == OutboundStatus.ALLOCATED,
                ResultCode.INVALID_PARAMS, "已开始拣货的出库单不能取消");

        List<PickTask> tasks = pickTaskMapper.selectList(Wrappers.<PickTask>lambdaQuery()
                .eq(PickTask::getOutboundOrderId, before.getId())
                .ne(PickTask::getStatus, PickStatus.CANCELLED)
                .last("limit 10000"));
        Zssert.check(tasks.stream().allMatch(e -> nvl(e.getPickedQty()).compareTo(ZERO) == 0),
                ResultCode.INVALID_PARAMS, "已拣货的出库单不能取消");

        OutboundService.OutboundOrderDTO cancelled =
                changeStatusAndReload(before, OutboundStatus.CANCELLED, operator);
        List<StockProcessor.ChangeDTO> changes = new ArrayList<>();
        tasks.forEach(task -> {
            changes.add(releaseStock(cancelled, task, operator));
            cancelTask(task, operator);
        });

        publishStatus(before, cancelled, operator);
        return ProcessResult.success(OutboundProcessor.ActionDTO.builder()
                .order(cancelled).changes(changes).build());
    }

    private StockProcessor.ChangeDTO releaseStock(OutboundService.OutboundOrderDTO order,
                                                  PickTask task, WebOperator operator) {
        Map<String, Object> params = new HashMap<>();
        params.put("qty", task.getPickQty());
        params.put("sourceType", SourceType.OUTBOUND.name());
        params.put("sourceId", order.getId());
        params.put("sourceItemId", task.getOutboundItemId());
        params.put("relatedOrderNo", order.getCode());
        params.put("reason", "出库单取消释放");
        params.put("remark", "出库单取消释放");
        return stockService.process(StockService.ProcessReq.builder()
                        .action(StockProcessor.Action.ORDER_RELEASE)
                        .lpnId(task.getLpnId())
                        .params(params)
                        .operator(operator)
                        .build())
                .data(StockProcessor.ChangeDTO.class);
    }

    private void cancelTask(PickTask task, WebOperator operator) {
        int version = task.getVersion() == null ? 0 : task.getVersion();
        int updated = pickTaskMapper.update(Wrappers.<PickTask>lambdaUpdate()
                .eq(PickTask::getId, task.getId())
                .eq(PickTask::getVersion, version)
                .set(PickTask::getStatus, PickStatus.CANCELLED)
                .set(PickTask::getVersion, version + 1)
                .set(PickTask::getModifier, operator.getOperatorName())
                .set(PickTask::getModifierId, operator.getOperatorId()));
        Zssert.check(updated > 0, ResultCode.INVALID_PARAMS, "拣货任务已被他人修改，请刷新后重试");
    }

    @Data
    public static class Param {
        Integer version;
    }
}
