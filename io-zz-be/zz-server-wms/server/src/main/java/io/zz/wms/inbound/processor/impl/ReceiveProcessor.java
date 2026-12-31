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
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockService;
import io.zz.wms.inbound.dao.InboundItemMapper;
import io.zz.wms.inbound.dao.InboundOrderMapper;
import io.zz.wms.inbound.domain.InboundItem;
import io.zz.wms.inbound.domain.InboundOrder;
import io.zz.wms.inbound.domain.InboundOrder.InboundStatus;
import io.zz.wms.inbound.domain.InboundOrder.InboundType;
import io.zz.wms.inbound.processor.InboundProcessor;
import io.zz.wms.inbound.service.InboundService;
import lombok.Data;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** 收货：按明细行建在途 / 直达库位的 LPN，写 IN 流水并累加明细实收进度。 */
@Component("inboundReceiveProcessor")
public class ReceiveProcessor extends AbstractInboundProcessor {

    private final InboundItemMapper inboundItemMapper;
    private final StockRecordMapper stockRecordMapper;
    private final LpnMapper lpnMapper;
    private final StockService stockService;

    public ReceiveProcessor(InboundService inboundService, InboundOrderMapper inboundOrderMapper,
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
        Zssert.checkNonNull(param.getQty(), ResultCode.INVALID_PARAMS, "收货数量不能为空");
        Zssert.check(param.getQty().compareTo(BigDecimal.ZERO) > 0, ResultCode.INVALID_PARAMS,
                "收货数量必须大于 0");

        InboundService.InboundOrderDTO before = context.requireOrder();
        Zssert.check(before.getStatus() == InboundStatus.ARRIVED || before.getStatus() == InboundStatus.RECEIVING,
                ResultCode.INVALID_PARAMS, "当前状态[{}]不允许收货", before.getStatus());
        InboundItem item = requireItem(before.getId(), param.getItemId());
        Zssert.check(nvl(item.getReceivedQty()).add(param.getQty())
                        .compareTo(nvl(item.getPlanQty())) <= 0,
                ResultCode.INVALID_PARAMS, "累计实收不能超过计划量");

        StockProcessor.ChangeDTO change = receiveStock(before, item, param, context.getOperator());
        addReceivedQty(item, param.getQty(), context.getOperator());

        InboundService.InboundOrderDTO after = advanceByProgress(before, context.getOperator());
        publishStatus(before, after, context.getOperator());
        return ProcessResult.success(InboundProcessor.ActionDTO.builder()
                .order(after).change(change).build());
    }

    /** 子表入口必须先经父单校验归属，避免跨租户越权。 */
    private InboundItem requireItem(Long orderId, Long itemId) {
        Zssert.checkNonNull(itemId, ResultCode.INVALID_PARAMS, "入库明细 id 不能为空");
        InboundItem item = inboundItemMapper.selectOne(Wrappers.<InboundItem>lambdaQuery()
                .eq(InboundItem::getId, itemId)
                .eq(InboundItem::getOrderId, orderId));
        Zssert.checkNonNull(item, ResultCode.ENTITY_NOT_FOUND, "入库明细不存在");
        return item;
    }

    /** 把计划行 + 收货参数转成 core 的 RECEIVE 动作，库存写入仍由 core 完成。 */
    private StockProcessor.ChangeDTO receiveStock(InboundOrder order, InboundItem item,
                                                  Param param, WebOperator operator) {
        StockBizType bizType = order.getInboundType() == InboundType.PURCHASE
                ? StockBizType.PURCHASE_IN : StockBizType.RETURN_IN;
        Map<String, Object> params = new HashMap<>();
        params.put("warehouseId", order.getWarehouseId());
        params.put("locationId", param.getLocationId());
        params.put("skuId", item.getSkuId());
        params.put("skuCode", item.getSkuCode());
        params.put("skuName", item.getSkuName());
        params.put("batchNo", Optional.ofNullable(param.getBatchNo()).orElse(item.getBatchNo()));
        params.put("expiryDate", Optional.ofNullable(param.getExpiryDate()).orElse(item.getExpiryDate()));
        params.put("productionDate", param.getProductionDate());
        params.put("unitWeight", param.getUnitWeight());
        params.put("unitVolume", param.getUnitVolume());
        params.put("qty", param.getQty());
        params.put("bizType", bizType.name());
        params.put("sourceType", SourceType.INBOUND.name());
        params.put("sourceId", order.getId());
        params.put("sourceItemId", item.getId());
        params.put("relatedOrderNo", order.getCode());
        params.put("remark", param.getRemark());
        if (StringUtils.isNotBlank(param.getLpnCode())) {
            params.put("code", param.getLpnCode().trim());
        }
        if (param.getLpnType() != null) {
            params.put("lpnType", param.getLpnType().name());
        }
        return stockService.process(StockService.ProcessReq.builder()
                        .action(StockProcessor.Action.RECEIVE)
                        .params(params)
                        .operator(operator)
                        .build())
                .data(StockProcessor.ChangeDTO.class);
    }

    /** 累加明细实收进度（作业缓存，非库存余额），version CAS。 */
    private void addReceivedQty(InboundItem item, BigDecimal delta, WebOperator operator) {
        int updated = inboundItemMapper.update(Wrappers.<InboundItem>lambdaUpdate()
                .eq(InboundItem::getId, item.getId())
                .eq(InboundItem::getOrderId, item.getOrderId())
                .eq(InboundItem::getVersion, item.getVersion())
                .set(InboundItem::getReceivedQty, nvl(item.getReceivedQty()).add(delta))
                .set(InboundItem::getVersion, item.getVersion() + 1)
                .set(InboundItem::getModifier, operator.getOperatorName())
                .set(InboundItem::getModifierId, operator.getOperatorId()));
        Zssert.check(updated > 0, ResultCode.INVALID_PARAMS, "入库明细已被他人修改，请刷新后重试");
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
        Long itemId;
        BigDecimal qty;
        /** 不传由发号器生成 */
        String lpnCode;
        Lpn.LpnType lpnType;
        /** 可空：传了表示收货即上架，LPN 直接落库位 */
        Long locationId;
        /** 不传取计划明细的批次 / 效期 */
        String batchNo;
        LocalDate productionDate;
        LocalDate expiryDate;
        BigDecimal unitWeight;
        BigDecimal unitVolume;
        String remark;
    }
}
