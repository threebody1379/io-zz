package io.zz.wms.inbound.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.inbound.dao.InboundOrderMapper;
import io.zz.wms.inbound.domain.InboundOrder.InboundStatus;
import io.zz.wms.inbound.processor.InboundProcessor;
import io.zz.wms.inbound.service.InboundService;
import lombok.Data;
import org.springframework.stereotype.Component;

/** 到货：CREATED → ARRIVED。 */
@Component("inboundArriveProcessor")
public class ArriveProcessor extends AbstractInboundProcessor {

    public ArriveProcessor(InboundService inboundService, InboundOrderMapper inboundOrderMapper,
                           EventProducer eventProducer) {
        super(inboundService, inboundOrderMapper, eventProducer);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        InboundService.InboundOrderDTO before = context.requireOrder();
        checkVersion(before, param.getVersion());
        Zssert.check(before.getStatus() == InboundStatus.CREATED, ResultCode.INVALID_PARAMS,
                "只有已创建的入库单可以到货");

        InboundService.InboundOrderDTO after = changeStatusAndReload(
                before, InboundStatus.ARRIVED, context.getOperator());
        publishStatus(before, after, context.getOperator());
        return ProcessResult.success(InboundProcessor.ActionDTO.builder().order(after).build());
    }

    @Data
    public static class Param {
        Integer version;
    }
}
