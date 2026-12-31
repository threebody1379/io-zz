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

/** 完成：全部明细收足且调入仓无在途 LPN 时推进到 COMPLETED。 */
@Component("transferCompleteProcessor")
public class CompleteProcessor extends AbstractTransferProcessor {

    public CompleteProcessor(TransferOrderMapper transferOrderMapper, TransferItemMapper transferItemMapper,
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
        Zssert.check(before.getStatus() == TransferStatus.RECEIVED || before.getStatus() == TransferStatus.IN_TRANSIT,
                ResultCode.INVALID_PARAMS, "只有已收货 / 在途的调拨单可以完成");
        Zssert.check(allReceived(before.getId()), ResultCode.INVALID_PARAMS, "仍有明细未收足计划量");
        Zssert.check(!hasInTransitLpn(before.getId()), ResultCode.INVALID_PARAMS, "仍有调拨 LPN 未上架");

        TransferService.TransferOrderDTO after = updateOrder(before, version, context.getOperator(),
                updater -> updater.set(TransferOrder::getStatus, TransferStatus.COMPLETED));
        return ProcessResult.success(TransferProcessor.ActionDTO.builder().order(after).build());
    }

    @Data
    public static class Param {
        Integer version;
    }
}
