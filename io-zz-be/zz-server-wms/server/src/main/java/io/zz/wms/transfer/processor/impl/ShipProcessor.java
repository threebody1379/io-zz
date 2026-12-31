package io.zz.wms.transfer.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockService;
import io.zz.wms.transfer.dao.TransferItemMapper;
import io.zz.wms.transfer.dao.TransferOrderMapper;
import io.zz.wms.transfer.domain.TransferItem;
import io.zz.wms.transfer.domain.TransferOrder;
import io.zz.wms.transfer.domain.TransferOrder.TransferStatus;
import io.zz.wms.transfer.processor.TransferProcessor;
import io.zz.wms.transfer.service.TransferService;
import lombok.Data;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** 调拨发运：按明细指定调出 LPN 与数量，逐笔回调 core 的 TRANSFER_SHIP 写两端流水。 */
@Component("transferOrderShipProcessor")
public class ShipProcessor extends AbstractTransferProcessor {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    public ShipProcessor(TransferOrderMapper transferOrderMapper, TransferItemMapper transferItemMapper,
                         StockRecordMapper stockRecordMapper, LpnMapper lpnMapper,
                         StockService stockService, EventProducer eventProducer,
                         TransferService transferService) {
        super(transferOrderMapper, transferItemMapper, stockRecordMapper, lpnMapper,
                stockService, eventProducer, transferService);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        TransferService.TransferOrderDTO before = context.requireOrder();
        int version = versionOf(before, param.getVersion());
        Zssert.check(before.getStatus() == TransferStatus.CREATED || before.getStatus() == TransferStatus.SHIPPED,
                ResultCode.INVALID_PARAMS, "当前状态[{}]不允许发运", before.getStatus());
        Zssert.check(!CollectionUtils.isEmpty(param.getItems()), ResultCode.INVALID_PARAMS, "发运明细不能为空");

        Set<Long> itemIds = param.getItems().stream().map(ShipItem::getItemId).collect(Collectors.toSet());
        Zssert.check(itemIds.size() == param.getItems().size(), ResultCode.INVALID_PARAMS, "发运明细行重复");
        Map<Long, TransferItem> items = new HashMap<>();
        Map<Long, BigDecimal> totals = new HashMap<>();
        param.getItems().forEach(shipItem -> {
            TransferItem item = requireItem(before.getId(), shipItem.getItemId());
            Zssert.check(!CollectionUtils.isEmpty(shipItem.getLines()), ResultCode.INVALID_PARAMS,
                    "明细[{}]发运行不能为空", item.getLineNo());
            BigDecimal total = shipItem.getLines().stream().map(ShipLine::getQty)
                    .filter(Objects::nonNull).reduce(ZERO, BigDecimal::add);
            Zssert.check(total.compareTo(ZERO) > 0, ResultCode.INVALID_PARAMS,
                    "明细[{}]发运数量必须大于 0", item.getLineNo());
            Zssert.check(nvl(item.getShippedQty()).add(total).compareTo(nvl(item.getPlanQty())) <= 0,
                    ResultCode.INVALID_PARAMS, "明细[{}]累计实发不能超过计划量", item.getLineNo());
            items.put(item.getId(), item);
            totals.put(item.getId(), total);
        });

        List<StockProcessor.TransferDTO> changes = new ArrayList<>();
        param.getItems().forEach(shipItem -> shipItem.getLines().forEach(line -> {
            Zssert.checkNonNull(line.getQty(), ResultCode.INVALID_PARAMS, "发运数量不能为空");
            Zssert.check(line.getQty().compareTo(ZERO) > 0, ResultCode.INVALID_PARAMS, "发运数量必须大于 0");
            changes.add(shipStock(before, items.get(shipItem.getItemId()), line.getLpnId(),
                    line.getLpnVersion(), line.getQty(), line.getRemark(), context.getOperator()));
        }));
        items.values().forEach(item -> addShippedQty(item, totals.get(item.getId()), context.getOperator()));

        TransferService.TransferOrderDTO after = updateOrder(before, version, context.getOperator(), updater -> {
            updater.set(TransferOrder::getStatus, TransferStatus.SHIPPED);
            if (before.getShipTime() == null) {
                updater.set(TransferOrder::getShipTime, LocalDateTime.now());
            }
        });
        return ProcessResult.success(TransferProcessor.ActionDTO.builder()
                .order(after).transferChanges(changes).build());
    }

    /** 库存真源由 core 的 TRANSFER_SHIP 同步处理调出扣减与调入在途。 */
    protected StockProcessor.TransferDTO shipStock(TransferService.TransferOrderDTO order, TransferItem item,
                                                 Long lpnId, Integer lpnVersion, BigDecimal qty,
                                                 String remark, WebOperator operator) {
        Map<String, Object> params = new HashMap<>();
        params.put("qty", qty);
        params.put("version", lpnVersion);
        params.put("fromWarehouseId", order.getFromWarehouseId());
        params.put("toWarehouseId", order.getToWarehouseId());
        params.put("sourceType", SourceType.TRANSFER.name());
        params.put("sourceId", order.getId());
        params.put("sourceItemId", item.getId());
        params.put("relatedOrderNo", order.getCode());
        params.put("reason", "调拨发运");
        params.put("remark", remark);
        return stockService.process(StockService.ProcessReq.builder()
                        .action(StockProcessor.Action.TRANSFER_SHIP)
                        .lpnId(lpnId)
                        .params(params)
                        .operator(operator)
                        .build())
                .data(StockProcessor.TransferDTO.class);
    }

    /** 累加明细实发数量（作业缓存，非库存余额），version CAS。 */
    protected void addShippedQty(TransferItem item, BigDecimal delta, WebOperator operator) {
        BigDecimal next = nvl(item.getShippedQty()).add(delta);
        int updated = transferItemMapper.update(Wrappers.<TransferItem>lambdaUpdate()
                .eq(TransferItem::getId, item.getId())
                .eq(TransferItem::getOrderId, item.getOrderId())
                .eq(TransferItem::getVersion, item.getVersion())
                .set(TransferItem::getShippedQty, next)
                .set(TransferItem::getVersion, item.getVersion() + 1)
                .set(TransferItem::getModifier, operator.getOperatorName())
                .set(TransferItem::getModifierId, operator.getOperatorId()));
        Zssert.check(updated > 0, ResultCode.INVALID_PARAMS, "调拨明细已被他人修改，请刷新后重试");
        item.setShippedQty(next);
        item.setVersion(item.getVersion() + 1);
    }

    @Data
    public static class Param {
        Integer version;
        List<ShipItem> items;
    }

    @Data
    public static class ShipItem {
        Long itemId;
        List<ShipLine> lines;
    }

    @Data
    public static class ShipLine {
        Long lpnId;
        /** 调出 LPN version，用于库存 CAS */
        Integer lpnVersion;
        BigDecimal qty;
        String remark;
    }
}
