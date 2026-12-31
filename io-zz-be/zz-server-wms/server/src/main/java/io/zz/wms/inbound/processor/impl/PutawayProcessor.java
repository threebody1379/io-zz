package io.zz.wms.inbound.processor.impl;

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
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockService;
import io.zz.wms.inbound.dao.InboundItemMapper;
import io.zz.wms.inbound.dao.InboundOrderMapper;
import io.zz.wms.inbound.domain.InboundItem;
import io.zz.wms.inbound.domain.InboundOrder.InboundStatus;
import io.zz.wms.inbound.processor.InboundProcessor;
import io.zz.wms.inbound.service.InboundService;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 上架：把订单收货生成的在途 LPN 落到目标库位，记 NONE 流水。 */
@Component("inboundPutawayProcessor")
public class PutawayProcessor extends AbstractInboundProcessor {

    private final InboundItemMapper inboundItemMapper;
    private final StockRecordMapper stockRecordMapper;
    private final LpnMapper lpnMapper;
    private final StockService stockService;

    public PutawayProcessor(InboundService inboundService, InboundOrderMapper inboundOrderMapper,
                            EventProducer eventProducer, InboundItemMapper inboundItemMapper,
                            StockRecordMapper stockRecordMapper, LpnMapper lpnMapper,
                            StockService stockService) {
        super(inboundService, inboundOrderMapper, eventProducer);
        this.inboundItemMapper = inboundItemMapper;
        this.stockRecordMapper = stockRecordMapper;
        this.lpnMapper = lpnMapper;
        this.stockService = stockService;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        InboundService.InboundOrderDTO before = context.requireOrder();
        Zssert.check(before.getStatus() == InboundStatus.RECEIVING || before.getStatus() == InboundStatus.ARRIVED,
                ResultCode.INVALID_PARAMS, "当前状态[{}]不允许上架", before.getStatus());

        StockProcessor.ChangeDTO change = putawayStock(before, param, context.getOperator());
        InboundService.InboundOrderDTO after = advanceByProgress(before, context.getOperator());
        publishStatus(before, after, context.getOperator());
        return ProcessResult.success(InboundProcessor.ActionDTO.builder()
                .order(after).change(change).build());
    }

    /** 先由已隔离的订单 + 本单收货流水确认 LPN 归属，再交给 core 的 PUTAWAY 动作。 */
    private StockProcessor.ChangeDTO putawayStock(InboundService.InboundOrderDTO order,
                                                  Param param, WebOperator operator) {
        Zssert.checkNonNull(param.getLpnId(), ResultCode.INVALID_PARAMS, "LPN id 不能为空");
        Zssert.checkNonNull(param.getTargetLocationId(), ResultCode.INVALID_PARAMS, "目标库位不能为空");
        StockRecord receipt = stockRecordMapper.selectOne(Wrappers.<StockRecord>lambdaQuery()
                .eq(StockRecord::getSourceType, SourceType.INBOUND)
                .eq(StockRecord::getSourceId, order.getId())
                .eq(StockRecord::getLpnId, param.getLpnId())
                .in(StockRecord::getBizType, RECEIPT_BIZ_TYPES)
                .orderByDesc(StockRecord::getId)
                .last("limit 1"));
        Zssert.checkNonNull(receipt, ResultCode.INVALID_PARAMS, "该 LPN 不是本单收货生成的库存");

        Map<String, Object> params = new HashMap<>();
        params.put("version", param.getLpnVersion());
        params.put("targetLocationId", param.getTargetLocationId());
        params.put("sourceType", SourceType.INBOUND.name());
        params.put("sourceId", order.getId());
        params.put("sourceItemId", receipt.getSourceItemId());
        params.put("relatedOrderNo", order.getCode());
        params.put("remark", param.getRemark());
        return stockService.process(StockService.ProcessReq.builder()
                        .action(StockProcessor.Action.PUTAWAY)
                        .lpnId(param.getLpnId())
                        .params(params)
                        .operator(operator)
                        .build())
                .data(StockProcessor.ChangeDTO.class);
    }

    /** 收足且无在途 LPN 时自动完成，否则保持 / 推进到收货中。 */
    private InboundService.InboundOrderDTO advanceByProgress(
            InboundService.InboundOrderDTO before, WebOperator operator) {
        InboundStatus target = allReceived(before.getId()) && !hasInTransitLpn(before.getId())
                ? InboundStatus.COMPLETED : InboundStatus.RECEIVING;
        if (target == before.getStatus()) {
            return before;
        }
        return changeStatusAndReload(before, target, operator);
    }

    private boolean allReceived(Long orderId) {
        List<InboundItem> items = inboundItemMapper.selectList(Wrappers.<InboundItem>lambdaQuery()
                .eq(InboundItem::getOrderId, orderId)
                .last("limit 10000"));
        return !items.isEmpty() && items.stream().allMatch(item ->
                nvl(item.getReceivedQty()).compareTo(nvl(item.getPlanQty())) >= 0);
    }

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
        /** 本单收货生成的在途 LPN */
        Long lpnId;
        /** 收货后 LPN 的版本号 */
        Integer lpnVersion;
        Long targetLocationId;
        String remark;
    }
}
