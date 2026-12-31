package io.zz.wms.inbound.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.inbound.dao.InboundOrderMapper;
import io.zz.wms.inbound.domain.InboundOrder;
import io.zz.wms.inbound.domain.InboundOrder.InboundStatus;
import io.zz.wms.inbound.event.inner.InboundEventCode;
import io.zz.wms.inbound.processor.InboundProcessor;
import io.zz.wms.inbound.service.InboundService;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/** 入库处理器基类：只放单据重载、状态推进与事件等所有动作共用的基础设施。 */
public abstract class AbstractInboundProcessor implements InboundProcessor {

    protected static final List<StockBizType> RECEIPT_BIZ_TYPES =
            List.of(StockBizType.PURCHASE_IN, StockBizType.RETURN_IN);

    protected final InboundService inboundService;
    protected final InboundOrderMapper inboundOrderMapper;
    protected final EventProducer eventProducer;

    protected AbstractInboundProcessor(InboundService inboundService,
                                       InboundOrderMapper inboundOrderMapper,
                                       EventProducer eventProducer) {
        this.inboundService = inboundService;
        this.inboundOrderMapper = inboundOrderMapper;
        this.eventProducer = eventProducer;
    }

    protected InboundService.InboundOrderDTO requireOrder(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "入库单 id 不能为空");
        return inboundService.list(InboundService.ListReq.builder().id(id).build()).stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("入库单不存在"));
    }

    protected void checkVersion(InboundOrder order, Integer expected) {
        Zssert.checkNonNull(expected, ResultCode.INVALID_PARAMS,
                "更新入库单必须携带version（列表/详情返回的版本号）");
        Zssert.check(Objects.equals(order.getVersion(), expected), ResultCode.INVALID_PARAMS,
                "入库单已被他人修改，请刷新后重试");
    }

    protected InboundService.InboundOrderDTO changeStatusAndReload(
            InboundService.InboundOrderDTO before, InboundStatus status, WebOperator operator) {
        int updated = inboundOrderMapper.update(Wrappers.<InboundOrder>lambdaUpdate()
                .eq(InboundOrder::getId, before.getId())
                .eq(InboundOrder::getVersion, before.getVersion())
                .set(InboundOrder::getStatus, status)
                .set(InboundOrder::getVersion, before.getVersion() + 1)
                .set(InboundOrder::getModifier, operator.getOperatorName())
                .set(InboundOrder::getModifierId, operator.getOperatorId()));
        Zssert.check(updated > 0, ResultCode.INVALID_PARAMS, "入库单已被他人修改，请刷新后重试");
        return requireOrder(before.getId());
    }

    protected void publishStatus(InboundService.InboundOrderDTO before,
                                 InboundService.InboundOrderDTO after, WebOperator operator) {
        eventProducer.send(InboundEventCode.INBOUND_ORDER_STATUS_CHANGED, CoreUpsertedPayload.builder()
                .refType(Log.RefType.INBOUND_ORDER.name())
                .refId(after.getId())
                .newValue(after)
                .oldValue(before)
                .operator(operator)
                .build());
    }

    protected static BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
