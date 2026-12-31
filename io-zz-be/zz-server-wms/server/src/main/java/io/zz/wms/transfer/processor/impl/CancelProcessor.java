package io.zz.wms.transfer.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.service.StockService;
import io.zz.wms.transfer.dao.TransferItemMapper;
import io.zz.wms.transfer.dao.TransferOrderMapper;
import io.zz.wms.transfer.domain.TransferOrder;
import io.zz.wms.transfer.domain.TransferOrder.TransferStatus;
import io.zz.wms.transfer.processor.TransferProcessor;
import io.zz.wms.transfer.service.TransferService;
import lombok.Data;
import org.springframework.stereotype.Component;

/** 取消：尚未发运且没有调拨流水的单据推进到 CANCELLED。 */
@Component("transferCancelProcessor")
public class CancelProcessor extends AbstractTransferProcessor {

    public CancelProcessor(TransferOrderMapper transferOrderMapper, TransferItemMapper transferItemMapper,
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
        Zssert.check(before.getStatus() == TransferStatus.CREATED, ResultCode.INVALID_PARAMS,
                "已发运的调拨单不能取消");
        Zssert.check(stockRecordMapper.selectCount(Wrappers.<StockRecord>lambdaQuery()
                        .eq(StockRecord::getSourceType, SourceType.TRANSFER)
                        .eq(StockRecord::getSourceId, before.getId())) == 0,
                ResultCode.INVALID_PARAMS, "已发生调拨流水的单据不能取消");

        TransferService.TransferOrderDTO after = updateOrder(before, version, context.getOperator(),
                updater -> updater.set(TransferOrder::getStatus, TransferStatus.CANCELLED));
        return ProcessResult.success(TransferProcessor.ActionDTO.builder().order(after).build());
    }

    @Data
    public static class Param {
        Integer version;
    }
}
