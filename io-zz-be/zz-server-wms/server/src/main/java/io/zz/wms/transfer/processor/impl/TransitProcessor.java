package io.zz.wms.transfer.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.service.StockService;
import io.zz.wms.transfer.dao.TransferItemMapper;
import io.zz.wms.transfer.dao.TransferOrderMapper;
import io.zz.wms.transfer.domain.TransferOrder;
import io.zz.wms.transfer.domain.TransferOrder.TransferStatus;
import io.zz.wms.transfer.processor.TransferProcessor;
import io.zz.wms.transfer.service.TransferService;
import lombok.Data;
import org.springframework.stereotype.Component;

/** 在途确认：调出仓已发运后推进到 IN_TRANSIT，仅改单据状态，不动库存。 */
@Component("transferTransitProcessor")
public class TransitProcessor extends AbstractTransferProcessor {

    public TransitProcessor(TransferOrderMapper transferOrderMapper, TransferItemMapper transferItemMapper,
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
        Zssert.check(before.getStatus() == TransferStatus.SHIPPED, ResultCode.INVALID_PARAMS,
                "只有已发运的调拨单可以确认在途");

        TransferService.TransferOrderDTO after = updateOrder(before, version, context.getOperator(),
                updater -> updater.set(TransferOrder::getStatus, TransferStatus.IN_TRANSIT));
        return ProcessResult.success(TransferProcessor.ActionDTO.builder().order(after).build());
    }

    @Data
    public static class Param {
        Integer version;
    }
}
