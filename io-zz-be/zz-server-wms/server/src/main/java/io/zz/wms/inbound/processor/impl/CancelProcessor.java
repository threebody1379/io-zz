package io.zz.wms.inbound.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.inbound.dao.InboundOrderMapper;
import io.zz.wms.inbound.domain.InboundOrder.InboundStatus;
import io.zz.wms.inbound.processor.InboundProcessor;
import io.zz.wms.inbound.service.InboundService;
import lombok.Data;
import org.springframework.stereotype.Component;

/** 取消：尚未发生收货的单据推进到 CANCELLED。 */
@Component("inboundCancelProcessor")
public class CancelProcessor extends AbstractInboundProcessor {

    private final StockRecordMapper stockRecordMapper;

    public CancelProcessor(InboundService inboundService, InboundOrderMapper inboundOrderMapper,
                           EventProducer eventProducer, StockRecordMapper stockRecordMapper) {
        super(inboundService, inboundOrderMapper, eventProducer);
        this.stockRecordMapper = stockRecordMapper;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        InboundService.InboundOrderDTO before = context.requireOrder();
        checkVersion(before, param.getVersion());
        Zssert.check(before.getStatus() == InboundStatus.CREATED || before.getStatus() == InboundStatus.ARRIVED,
                ResultCode.INVALID_PARAMS, "已开始收货的入库单不能取消");
        long receiptCount = stockRecordMapper.selectCount(Wrappers.<StockRecord>lambdaQuery()
                .eq(StockRecord::getSourceType, SourceType.INBOUND)
                .eq(StockRecord::getSourceId, before.getId()));
        Zssert.check(receiptCount == 0, ResultCode.INVALID_PARAMS, "已发生收货流水的入库单不能取消");

        InboundService.InboundOrderDTO after = changeStatusAndReload(
                before, InboundStatus.CANCELLED, context.getOperator());
        publishStatus(before, after, context.getOperator());
        return ProcessResult.success(InboundProcessor.ActionDTO.builder().order(after).build());
    }

    @Data
    public static class Param {
        Integer version;
    }
}
