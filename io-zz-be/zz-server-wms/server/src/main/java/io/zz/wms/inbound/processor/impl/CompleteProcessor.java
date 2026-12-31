package io.zz.wms.inbound.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.inbound.dao.InboundItemMapper;
import io.zz.wms.inbound.dao.InboundOrderMapper;
import io.zz.wms.inbound.domain.InboundItem;
import io.zz.wms.inbound.domain.InboundOrder.InboundStatus;
import io.zz.wms.inbound.processor.InboundProcessor;
import io.zz.wms.inbound.service.InboundService;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/** 完成：所有明细行收足且无在途 LPN 时推进到 COMPLETED。 */
@Component("inboundCompleteProcessor")
public class CompleteProcessor extends AbstractInboundProcessor {

    private final InboundItemMapper inboundItemMapper;
    private final StockRecordMapper stockRecordMapper;
    private final LpnMapper lpnMapper;

    public CompleteProcessor(InboundService inboundService, InboundOrderMapper inboundOrderMapper,
                             EventProducer eventProducer, InboundItemMapper inboundItemMapper,
                             StockRecordMapper stockRecordMapper, LpnMapper lpnMapper) {
        super(inboundService, inboundOrderMapper, eventProducer);
        this.inboundItemMapper = inboundItemMapper;
        this.stockRecordMapper = stockRecordMapper;
        this.lpnMapper = lpnMapper;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        InboundService.InboundOrderDTO before = context.requireOrder();
        checkVersion(before, param.getVersion());
        Zssert.check(before.getStatus() == InboundStatus.RECEIVING, ResultCode.INVALID_PARAMS,
                "只有收货中的入库单可以完成");
        Zssert.check(allReceived(before.getId()), ResultCode.INVALID_PARAMS, "仍有明细未收足计划量");
        Zssert.check(!hasInTransitLpn(before.getId()), ResultCode.INVALID_PARAMS, "仍有收货 LPN 未上架");

        InboundService.InboundOrderDTO after = changeStatusAndReload(
                before, InboundStatus.COMPLETED, context.getOperator());
        publishStatus(before, after, context.getOperator());
        return ProcessResult.success(InboundProcessor.ActionDTO.builder().order(after).build());
    }

    private boolean allReceived(Long orderId) {
        List<InboundItem> items = inboundItemMapper.selectList(Wrappers.<InboundItem>lambdaQuery()
                .eq(InboundItem::getOrderId, orderId)
                .last("limit 10000"));
        return !items.isEmpty() && items.stream().allMatch(item ->
                nvl(item.getReceivedQty()).compareTo(nvl(item.getPlanQty())) >= 0);
    }

    /** 本单收货流水生成的 LPN 中仍有未落库位的，即为在途。 */
    private boolean hasInTransitLpn(Long orderId) {
        List<Long> lpnIds = stockRecordMapper.selectList(Wrappers.<StockRecord>lambdaQuery()
                        .select(StockRecord::getLpnId)
                        .eq(StockRecord::getSourceType, SourceType.INBOUND)
                        .eq(StockRecord::getSourceId, orderId)
                        .in(StockRecord::getBizType, RECEIPT_BIZ_TYPES)
                        .last("limit 10000"))
                .stream().map(StockRecord::getLpnId).filter(Objects::nonNull).distinct().toList();
        return !lpnIds.isEmpty() && lpnMapper.selectCount(Wrappers.<Lpn>lambdaQuery()
                .in(Lpn::getId, lpnIds)
                .isNull(Lpn::getLocationId)) > 0;
    }

    @Data
    public static class Param {
        Integer version;
    }
}
