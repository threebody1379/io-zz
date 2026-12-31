package io.zz.wms.outbound.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.outbound.dao.CheckTaskMapper;
import io.zz.wms.outbound.dao.OutboundItemMapper;
import io.zz.wms.outbound.dao.OutboundOrderMapper;
import io.zz.wms.outbound.dao.PickTaskMapper;
import io.zz.wms.outbound.domain.OutboundOrder.OutboundStatus;
import io.zz.wms.outbound.processor.OutboundProcessor;
import io.zz.wms.outbound.service.OutboundService;
import lombok.Data;
import org.springframework.stereotype.Component;

/** 完成：已发货且无剩余锁定库存时推进到 COMPLETED。 */
@Component("outboundCompleteProcessor")
public class CompleteProcessor extends AbstractOutboundProcessor {

    public CompleteProcessor(OutboundService outboundService, OutboundOrderMapper outboundOrderMapper,
                             OutboundItemMapper outboundItemMapper, PickTaskMapper pickTaskMapper,
                             CheckTaskMapper checkTaskMapper, StockRecordMapper stockRecordMapper,
                             EventProducer eventProducer) {
        super(outboundService, outboundOrderMapper, outboundItemMapper, pickTaskMapper,
                checkTaskMapper, stockRecordMapper, eventProducer);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        OutboundService.OutboundOrderDTO before = context.requireOrder();
        checkVersion(before, param.getVersion());
        Zssert.check(before.getStatus() == OutboundStatus.SHIPPED, ResultCode.INVALID_PARAMS,
                "只有已发货的出库单可以完成");
        Zssert.check(netLocked(before.getId()).compareTo(ZERO) <= 0, ResultCode.INVALID_PARAMS,
                "仍有锁定库存未发货或未释放");

        OutboundService.OutboundOrderDTO after = changeStatusAndReload(
                before, OutboundStatus.COMPLETED, operator);
        publishStatus(before, after, operator);
        return ProcessResult.success(OutboundProcessor.ActionDTO.builder().order(after).build());
    }

    @Data
    public static class Param {
        Integer version;
    }
}
