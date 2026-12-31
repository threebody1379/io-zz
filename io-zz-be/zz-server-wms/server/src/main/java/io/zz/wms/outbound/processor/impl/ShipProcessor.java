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
import io.zz.wms.outbound.domain.CheckTask;
import io.zz.wms.outbound.domain.CheckTask.CheckTaskStatus;
import io.zz.wms.outbound.domain.OutboundOrder.OutboundStatus;
import io.zz.wms.outbound.domain.PickTask;
import io.zz.wms.outbound.processor.OutboundProcessor;
import io.zz.wms.outbound.service.OutboundService;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 发货：复核通过后逐笔调用 core ORDER_SHIP 扣减锁定库存，写 OUT 流水并推进到 SHIPPED。 */
@Component("outboundShipProcessor")
public class ShipProcessor extends AbstractOutboundProcessor {

    private final StockService stockService;

    public ShipProcessor(OutboundService outboundService, OutboundOrderMapper outboundOrderMapper,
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
        Zssert.check(before.getStatus() == OutboundStatus.CHECKED, ResultCode.INVALID_PARAMS,
                "只有已复核的出库单可以发货");

        // 先 CAS 占住单据，防止并发重复发货；任一扣减失败随事务整体回滚。
        OutboundService.OutboundOrderDTO shipped =
                changeStatusAndReload(before, OutboundStatus.SHIPPED, operator);

        List<CheckTask> tasks = checkTaskMapper.selectList(Wrappers.<CheckTask>lambdaQuery()
                .eq(CheckTask::getOutboundOrderId, before.getId())
                .eq(CheckTask::getStatus, CheckTaskStatus.PASSED)
                .orderByAsc(CheckTask::getId)
                .last("limit 10000"));
        Zssert.checkNotEmpty(tasks, ResultCode.INVALID_PARAMS, "出库单没有复核通过的任务");

        List<StockProcessor.ChangeDTO> changes = new ArrayList<>();
        tasks.forEach(task -> {
            BigDecimal qty = nvl(task.getCheckedQty());
            if (qty.compareTo(ZERO) <= 0) {
                return;
            }
            changes.add(shipStock(shipped, task, qty, operator));
        });
        Zssert.checkNotEmpty(changes, ResultCode.INVALID_PARAMS, "没有可发货的数量");

        publishStatus(before, shipped, operator);
        return ProcessResult.success(OutboundProcessor.ActionDTO.builder()
                .order(shipped).changes(changes).build());
    }

    /** ORDER_SHIP 只扣 locked 与 total，冻结库存不可出库；扣减真源仍在 core。 */
    private StockProcessor.ChangeDTO shipStock(OutboundService.OutboundOrderDTO order,
                                               CheckTask task, BigDecimal qty, WebOperator operator) {
        Long sourceItemId = null;
        if ("PICK_TASK".equals(task.getSourceType())) {
            PickTask pickTask = pickTaskMapper.selectById(task.getSourceId());
            sourceItemId = pickTask == null ? null : pickTask.getOutboundItemId();
        }
        Map<String, Object> params = new HashMap<>();
        params.put("qty", qty);
        params.put("sourceType", SourceType.OUTBOUND.name());
        params.put("sourceId", order.getId());
        params.put("sourceItemId", sourceItemId);
        params.put("relatedOrderNo", order.getCode());
        params.put("reason", "复核通过发货");
        params.put("remark", "复核通过发货");
        return stockService.process(StockService.ProcessReq.builder()
                        .action(StockProcessor.Action.ORDER_SHIP)
                        .lpnId(task.getLpnId())
                        .params(params)
                        .operator(operator)
                        .build())
                .data(StockProcessor.ChangeDTO.class);
    }

    @Data
    public static class Param {
        Integer version;
    }
}
