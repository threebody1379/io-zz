package io.zz.wms.transfer.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** 调拨收货：按调入仓在途 LPN 上架，写 PUTAWAY 流水并累计明细实收进度。 */
@Component("transferReceiveProcessor")
public class ReceiveProcessor extends AbstractTransferProcessor {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    public ReceiveProcessor(TransferOrderMapper transferOrderMapper, TransferItemMapper transferItemMapper,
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
        Zssert.check(before.getStatus() == TransferStatus.SHIPPED
                        || before.getStatus() == TransferStatus.IN_TRANSIT
                        || before.getStatus() == TransferStatus.RECEIVED,
                ResultCode.INVALID_PARAMS, "当前状态[{}]不允许收货", before.getStatus());
        Zssert.check(!CollectionUtils.isEmpty(param.getItems()), ResultCode.INVALID_PARAMS, "收货明细不能为空");

        Set<Long> itemIds = param.getItems().stream().map(ReceiveItem::getItemId).collect(Collectors.toSet());
        Zssert.check(itemIds.size() == param.getItems().size(), ResultCode.INVALID_PARAMS, "收货明细行重复");
        Map<Long, TransferItem> items = new HashMap<>();
        Map<Long, BigDecimal> totals = new HashMap<>();
        Map<Long, Lpn> lpns = new HashMap<>();
        Set<Long> lpnIds = new HashSet<>();
        for (ReceiveItem receiveItem : param.getItems()) {
            TransferItem item = requireItem(before.getId(), receiveItem.getItemId());
            Zssert.check(!CollectionUtils.isEmpty(receiveItem.getLines()), ResultCode.INVALID_PARAMS,
                    "明细[{}]收货行不能为空", item.getLineNo());
            BigDecimal total = ZERO;
            for (ReceiveLine line : receiveItem.getLines()) {
                Zssert.checkNonNull(line.getLpnId(), ResultCode.INVALID_PARAMS, "在途 LPN id 不能为空");
                Zssert.check(lpnIds.add(line.getLpnId()), ResultCode.INVALID_PARAMS, "在途 LPN 重复");
                Lpn lpn = requireInTransitLpn(before.getId(), item.getId(), line.getLpnId());
                lpns.put(lpn.getId(), lpn);
                Zssert.check(Objects.equals(lpn.getWarehouseId(), before.getToWarehouseId()),
                        ResultCode.INVALID_PARAMS, "LPN 不属于调入仓");
                BigDecimal qty = nvl(lpn.getTotalQty());
                Zssert.check(qty.compareTo(ZERO) > 0, ResultCode.INVALID_PARAMS, "在途 LPN 数量必须大于 0");
                total = total.add(qty);
            }
            Zssert.check(nvl(item.getReceivedQty()).add(total).compareTo(nvl(item.getPlanQty())) <= 0,
                    ResultCode.INVALID_PARAMS, "明细[{}]累计实收不能超过计划量", item.getLineNo());
            items.put(item.getId(), item);
            totals.put(item.getId(), total);
        }

        List<StockProcessor.ChangeDTO> changes = new ArrayList<>();
        for (ReceiveItem receiveItem : param.getItems()) {
            TransferItem item = items.get(receiveItem.getItemId());
            for (ReceiveLine line : receiveItem.getLines()) {
                Lpn lpn = lpns.get(line.getLpnId());
                changes.add(receiveStock(before, item, lpn, line.getTargetLocationId(),
                        line.getRemark(), context.getOperator()));
            }
        }
        items.values().forEach(item -> addReceivedQty(item, totals.get(item.getId()), context.getOperator()));

        TransferStatus target = allReceived(before.getId()) && !hasInTransitLpn(before.getId())
                ? TransferStatus.COMPLETED : TransferStatus.RECEIVED;
        TransferService.TransferOrderDTO after = updateOrder(before, version, context.getOperator(), updater -> {
            updater.set(TransferOrder::getStatus, target);
            if (before.getReceiveTime() == null) {
                updater.set(TransferOrder::getReceiveTime, LocalDateTime.now());
            }
        });
        return ProcessResult.success(TransferProcessor.ActionDTO.builder()
                .order(after).stockChanges(changes).build());
    }

    /** 子表入口必须先经父单流水反查归属，避免跨租户越权。 */
    protected Lpn requireInTransitLpn(Long orderId, Long itemId, Long lpnId) {
        Zssert.checkNonNull(lpnId, ResultCode.INVALID_PARAMS, "在途 LPN id 不能为空");
        Long matched = stockRecordMapper.selectList(Wrappers.<StockRecord>lambdaQuery()
                        .select(StockRecord::getLpnId)
                        .eq(StockRecord::getSourceType, SourceType.TRANSFER)
                        .eq(StockRecord::getSourceId, orderId)
                        .eq(StockRecord::getSourceItemId, itemId)
                        .eq(StockRecord::getBizType, StockBizType.TRANSFER_IN)
                        .eq(StockRecord::getLpnId, lpnId)
                        .last("limit 1"))
                .stream().map(StockRecord::getLpnId).findFirst().orElse(null);
        Zssert.checkNonNull(matched, ResultCode.ENTITY_NOT_FOUND, "LPN 不属于当前调拨明细的在途库存");
        Lpn lpn = lpnMapper.selectById(lpnId);
        Zssert.checkNonNull(lpn, ResultCode.ENTITY_NOT_FOUND, "在途 LPN 不存在");
        Zssert.check(lpn.getLocationId() == null, ResultCode.INVALID_PARAMS,
                "LPN[{}]已上架，不能重复收货", lpn.getCode());
        return lpn;
    }

    /** 调入确认：在途 LPN 上架，数量与冻结单都不动。 */
    protected StockProcessor.ChangeDTO receiveStock(TransferService.TransferOrderDTO order, TransferItem item,
                                                  Lpn lpn, Long targetLocationId,
                                                  String remark, WebOperator operator) {
        Map<String, Object> params = new HashMap<>();
        params.put("version", lpn.getVersion());
        params.put("targetLocationId", targetLocationId);
        params.put("sourceType", SourceType.TRANSFER.name());
        params.put("sourceId", order.getId());
        params.put("sourceItemId", item.getId());
        params.put("relatedOrderNo", order.getCode());
        params.put("reason", "调拨收货");
        params.put("remark", remark);
        return stockService.process(StockService.ProcessReq.builder()
                        .action(StockProcessor.Action.PUTAWAY)
                        .lpnId(lpn.getId())
                        .params(params)
                        .operator(operator)
                        .build())
                .data(StockProcessor.ChangeDTO.class);
    }

    /** 累加明细实收数量（作业缓存，非库存余额），version CAS。 */
    protected void addReceivedQty(TransferItem item, BigDecimal delta, WebOperator operator) {
        BigDecimal next = nvl(item.getReceivedQty()).add(delta);
        int updated = transferItemMapper.update(Wrappers.<TransferItem>lambdaUpdate()
                .eq(TransferItem::getId, item.getId())
                .eq(TransferItem::getOrderId, item.getOrderId())
                .eq(TransferItem::getVersion, item.getVersion())
                .set(TransferItem::getReceivedQty, next)
                .set(TransferItem::getVersion, item.getVersion() + 1)
                .set(TransferItem::getModifier, operator.getOperatorName())
                .set(TransferItem::getModifierId, operator.getOperatorId()));
        Zssert.check(updated > 0, ResultCode.INVALID_PARAMS, "调拨明细已被他人修改，请刷新后重试");
        item.setReceivedQty(next);
        item.setVersion(item.getVersion() + 1);
    }

    @Data
    public static class Param {
        Integer version;
        List<ReceiveItem> items;
    }

    @Data
    public static class ReceiveItem {
        Long itemId;
        List<ReceiveLine> lines;
    }

    @Data
    public static class ReceiveLine {
        Long lpnId;
        Long targetLocationId;
        String remark;
    }
}
