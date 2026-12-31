package io.zz.wms.transfer.processor.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.core.service.StockService;
import io.zz.wms.transfer.dao.TransferItemMapper;
import io.zz.wms.transfer.dao.TransferOrderMapper;
import io.zz.wms.transfer.domain.TransferItem;
import io.zz.wms.transfer.domain.TransferOrder;
import io.zz.wms.transfer.event.inner.TransferEventCode;
import io.zz.wms.transfer.processor.TransferProcessor;
import io.zz.wms.transfer.service.TransferService;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * 调拨处理器基类：只放多个动作共用的单据 CAS 推进、子表归属校验、在途反查与进度判定。
 * 各动作特有的校验、库存回调与明细进度回写留在自己的 processor 中。
 */
public abstract class AbstractTransferProcessor implements TransferProcessor {

    protected static final int MAX_ITEMS = 10000;

    protected final TransferOrderMapper transferOrderMapper;
    protected final TransferItemMapper transferItemMapper;
    protected final StockRecordMapper stockRecordMapper;
    protected final LpnMapper lpnMapper;
    protected final StockService stockService;
    protected final EventProducer eventProducer;
    protected final TransferService transferService;

    protected AbstractTransferProcessor(TransferOrderMapper transferOrderMapper,
                                        TransferItemMapper transferItemMapper,
                                        StockRecordMapper stockRecordMapper,
                                        LpnMapper lpnMapper,
                                        StockService stockService,
                                        EventProducer eventProducer,
                                        TransferService transferService) {
        this.transferOrderMapper = transferOrderMapper;
        this.transferItemMapper = transferItemMapper;
        this.stockRecordMapper = stockRecordMapper;
        this.lpnMapper = lpnMapper;
        this.stockService = stockService;
        this.eventProducer = eventProducer;
        this.transferService = transferService;
    }

    protected int versionOf(TransferService.TransferOrderDTO order, Integer expected) {
        Integer current = order.getVersion();
        Zssert.checkNonNull(current, ResultCode.INVALID_PARAMS, "数据缺少版本号，请刷新后重试");
        if (expected != null) {
            Zssert.check(Objects.equals(current, expected), ResultCode.INVALID_PARAMS,
                    "调拨单已被他人修改，请刷新后重试");
        }
        return current;
    }

    /** 按期望版本推进调拨单字段（version CAS），返回推进后的单据并发布状态变更事件。 */
    protected TransferService.TransferOrderDTO updateOrder(TransferService.TransferOrderDTO before, int version,
                                                            WebOperator operator,
                                                            Consumer<LambdaUpdateWrapper<TransferOrder>> fields) {
        LambdaUpdateWrapper<TransferOrder> updater = Wrappers.<TransferOrder>lambdaUpdate()
                .eq(TransferOrder::getId, before.getId())
                .eq(TransferOrder::getVersion, version)
                .set(TransferOrder::getVersion, version + 1)
                .set(TransferOrder::getModifier, operator.getOperatorName())
                .set(TransferOrder::getModifierId, operator.getOperatorId());
        fields.accept(updater);
        Zssert.check(transferOrderMapper.update(updater) == 1, ResultCode.INVALID_PARAMS,
                "调拨单已被他人修改，请刷新后重试");
        TransferService.TransferOrderDTO after = reload(before.getId());
        eventProducer.send(TransferEventCode.TRANSFER_ORDER_STATUS_CHANGED, CoreUpsertedPayload.builder()
                .refType(Log.RefType.TRANSFER_ORDER.name())
                .refId(after.getId())
                .newValue(after)
                .oldValue(before)
                .operator(operator)
                .build());
        return after;
    }

    private TransferService.TransferOrderDTO reload(Long orderId) {
        return transferService.list(TransferService.ListReq.builder().id(orderId).build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("调拨单不存在"));
    }

    /** 子表入口必须先经父单校验归属，避免跨租户越权。 */
    protected TransferItem requireItem(Long orderId, Long itemId) {
        Zssert.checkNonNull(itemId, ResultCode.INVALID_PARAMS, "调拨明细 id 不能为空");
        TransferItem item = transferItemMapper.selectOne(Wrappers.<TransferItem>lambdaQuery()
                .eq(TransferItem::getId, itemId)
                .eq(TransferItem::getOrderId, orderId));
        Zssert.checkNonNull(item, ResultCode.ENTITY_NOT_FOUND, "调拨明细不存在");
        return item;
    }

    protected boolean allReceived(Long orderId) {
        List<TransferItem> items = transferItemMapper.selectList(Wrappers.<TransferItem>lambdaQuery()
                .eq(TransferItem::getOrderId, orderId)
                .orderByAsc(TransferItem::getLineNo)
                .last("limit " + MAX_ITEMS));
        return !items.isEmpty() && items.stream().allMatch(item ->
                nvl(item.getReceivedQty()).compareTo(nvl(item.getPlanQty())) >= 0);
    }

    /** 调拨生成的在途 LPN：按调入流水反查，且仍未上架。 */
    protected List<Lpn> inTransitLpns(Long orderId) {
        List<Long> lpnIds = stockRecordMapper.selectList(Wrappers.<StockRecord>lambdaQuery()
                        .select(StockRecord::getLpnId)
                        .eq(StockRecord::getSourceType, SourceType.TRANSFER)
                        .eq(StockRecord::getSourceId, orderId)
                        .eq(StockRecord::getBizType, StockBizType.TRANSFER_IN)
                        .last("limit " + MAX_ITEMS))
                .stream().map(StockRecord::getLpnId).filter(Objects::nonNull).distinct().toList();
        if (lpnIds.isEmpty()) {
            return List.of();
        }
        return lpnMapper.selectList(Wrappers.<Lpn>lambdaQuery()
                .in(Lpn::getId, lpnIds)
                .isNull(Lpn::getLocationId)
                .gt(Lpn::getTotalQty, BigDecimal.ZERO)
                .last("limit " + MAX_ITEMS));
    }

    protected boolean hasInTransitLpn(Long orderId) {
        return !inTransitLpns(orderId).isEmpty();
    }

    protected BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
