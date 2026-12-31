package io.zz.wms.outbound.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockService;
import io.zz.wms.outbound.dao.CheckTaskMapper;
import io.zz.wms.outbound.dao.OutboundItemMapper;
import io.zz.wms.outbound.dao.OutboundOrderMapper;
import io.zz.wms.outbound.dao.PickTaskMapper;
import io.zz.wms.outbound.domain.OutboundItem;
import io.zz.wms.outbound.domain.OutboundOrder.OutboundStatus;
import io.zz.wms.outbound.domain.PickTask;
import io.zz.wms.outbound.domain.PickTask.PickStatus;
import io.zz.wms.outbound.processor.OutboundProcessor;
import io.zz.wms.outbound.service.OutboundService;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 分配：按 FEFO 从本仓上架 LPN 选型，逐笔调用 core ORDER_RESERVE（available → locked），
 * 同时为每次分配生成拣货任务；库存所有权仍属于 LPN，单据只持有作业任务。
 */
@Component("outboundAllocateProcessor")
public class AllocateProcessor extends AbstractOutboundProcessor {

    private final LpnMapper lpnMapper;
    private final StockService stockService;
    private final SeqnoClient seqnoClient;

    public AllocateProcessor(OutboundService outboundService, OutboundOrderMapper outboundOrderMapper,
                             OutboundItemMapper outboundItemMapper, PickTaskMapper pickTaskMapper,
                             CheckTaskMapper checkTaskMapper, StockRecordMapper stockRecordMapper,
                             EventProducer eventProducer, LpnMapper lpnMapper,
                             StockService stockService, SeqnoClient seqnoClient) {
        super(outboundService, outboundOrderMapper, outboundItemMapper, pickTaskMapper,
                checkTaskMapper, stockRecordMapper, eventProducer);
        this.lpnMapper = lpnMapper;
        this.stockService = stockService;
        this.seqnoClient = seqnoClient;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        OutboundService.OutboundOrderDTO before = context.requireOrder();
        checkVersion(before, param.getVersion());
        Zssert.check(before.getStatus() == OutboundStatus.CREATED, ResultCode.INVALID_PARAMS,
                "当前状态[{}]不允许分配库存", before.getStatus());

        // 先 CAS 占住单据，避免并发重复分配；任一库存动作失败会随事务回滚状态。
        OutboundService.OutboundOrderDTO allocated =
                changeStatusAndReload(before, OutboundStatus.ALLOCATED, operator);

        List<OutboundItem> items = outboundItemMapper.selectList(Wrappers.<OutboundItem>lambdaQuery()
                .eq(OutboundItem::getOrderId, before.getId())
                .orderByAsc(OutboundItem::getLineNo)
                .last("limit 10000"));
        Zssert.checkNotEmpty(items, ResultCode.INVALID_PARAMS, "出库单没有计划明细");

        List<PickTask> existing = pickTaskMapper.selectList(Wrappers.<PickTask>lambdaQuery()
                .eq(PickTask::getOutboundOrderId, before.getId())
                .ne(PickTask::getStatus, PickStatus.CANCELLED)
                .last("limit 10000"));
        Map<Long, BigDecimal> reservedByItem = sumBy(existing, PickTask::getOutboundItemId);
        Map<Long, BigDecimal> reservedByLpn = sumBy(existing, PickTask::getLpnId);

        List<StockProcessor.ChangeDTO> changes = new ArrayList<>();
        items.forEach(item -> {
            BigDecimal remaining = nvl(item.getPlanQty()).subtract(reservedByItem.getOrDefault(item.getId(), ZERO));
            if (remaining.compareTo(ZERO) <= 0) {
                return;
            }
            for (Lpn lpn : fefoCandidates(allocated, item)) {
                if (remaining.compareTo(ZERO) <= 0) {
                    break;
                }
                BigDecimal available = nvl(lpn.getAvailableQty())
                        .subtract(reservedByLpn.getOrDefault(lpn.getId(), ZERO));
                if (available.compareTo(ZERO) <= 0) {
                    continue;
                }
                BigDecimal qty = remaining.min(available);
                changes.add(reserveStock(allocated, item, lpn, qty, operator));
                createPickTask(allocated, item, lpn, qty, operator);
                reservedByItem.merge(item.getId(), qty, BigDecimal::add);
                reservedByLpn.merge(lpn.getId(), qty, BigDecimal::add);
                remaining = remaining.subtract(qty);
            }
            Zssert.check(remaining.compareTo(ZERO) <= 0, ResultCode.INVALID_PARAMS,
                    "SKU[{}]可用库存不足，尚缺 {}", item.getSkuId(), remaining);
        });

        publishStatus(before, allocated, operator);
        return ProcessResult.success(OutboundProcessor.ActionDTO.builder()
                .order(allocated).changes(changes).build());
    }

    /** 只选本仓已上架、可用的 LPN；FEFO 排序在 Java 侧做，避免 MySQL NULL 效期排在最前。 */
    private List<Lpn> fefoCandidates(OutboundService.OutboundOrderDTO order, OutboundItem item) {
        com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Lpn> query =
                Wrappers.<Lpn>lambdaQuery()
                        .eq(Lpn::getWarehouseId, order.getWarehouseId())
                        .eq(Lpn::getSkuId, item.getSkuId())
                        .isNotNull(Lpn::getLocationId)
                        .gt(Lpn::getAvailableQty, ZERO)
                        .last("limit 10000");
        if (item.getBatchNo() != null) {
            query.eq(Lpn::getBatchNo, item.getBatchNo());
        }
        if (item.getExpiryDate() != null) {
            query.eq(Lpn::getExpiryDate, item.getExpiryDate());
        }
        List<Lpn> candidates = new ArrayList<>(lpnMapper.selectList(query));
        candidates.sort(Comparator
                .comparing(Lpn::getExpiryDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Lpn::getId, Comparator.nullsLast(Comparator.naturalOrder())));
        return candidates;
    }

    /** 分配数量写入 core：available → locked，流水归属本出库单与明细行。 */
    private StockProcessor.ChangeDTO reserveStock(OutboundService.OutboundOrderDTO order, OutboundItem item,
                                                  Lpn lpn, BigDecimal qty, WebOperator operator) {
        Map<String, Object> params = new HashMap<>();
        params.put("qty", qty);
        params.put("sourceType", SourceType.OUTBOUND.name());
        params.put("sourceId", order.getId());
        params.put("sourceItemId", item.getId());
        params.put("relatedOrderNo", order.getCode());
        params.put("reason", "出库单库存分配");
        params.put("remark", "FEFO 自动分配");
        return stockService.process(StockService.ProcessReq.builder()
                        .action(StockProcessor.Action.ORDER_RESERVE)
                        .lpnId(lpn.getId())
                        .params(params)
                        .operator(operator)
                        .build())
                .data(StockProcessor.ChangeDTO.class);
    }

    private void createPickTask(OutboundService.OutboundOrderDTO order, OutboundItem item,
                                Lpn lpn, BigDecimal qty, WebOperator operator) {
        pickTaskMapper.insert(PickTask.builder()
                .code(seqnoClient.next(PickTask.SEQNO_SCENE))
                .waveId(order.getWaveId())
                .outboundOrderId(order.getId())
                .outboundItemId(item.getId())
                .warehouseId(lpn.getWarehouseId())
                .warehouseName(lpn.getWarehouseName())
                .locationId(lpn.getLocationId())
                .locationCode(lpn.getLocationCode())
                .lpnId(lpn.getId())
                .lpnCode(lpn.getCode())
                .skuId(lpn.getSkuId())
                .skuCode(lpn.getSkuCode())
                .skuName(lpn.getSkuName())
                .pickQty(qty)
                .pickedQty(ZERO)
                .status(PickStatus.PENDING)
                .operator("")
                .remark("自动分配生成")
                .version(0)
                .creator(operator.getOperatorName())
                .creatorId(operator.getOperatorId())
                .modifier(operator.getOperatorName())
                .modifierId(operator.getOperatorId())
                .build());
    }

    private Map<Long, BigDecimal> sumBy(List<PickTask> tasks, Function<PickTask, Long> key) {
        Map<Long, BigDecimal> result = new HashMap<>();
        tasks.forEach(task -> result.merge(key.apply(task), nvl(task.getPickQty()), BigDecimal::add));
        return result;
    }

    @Data
    public static class Param {
        Integer version;
    }
}
