package io.zz.wms.core.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.core.domain.Location;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord.Direction;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.processor.StockProcessor;
import lombok.Data;
import org.springframework.stereotype.Component;

/** 上架：在途 LPN 落到目标库位，数量与冻结单都不变，记 NONE 流水。 */
@Component
public class PutawayProcessor extends AbstractStockProcessor {

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Lpn before = context.requireLpn();
        checkLpnVersion(before, param.getVersion());
        Zssert.check(before.getLocationId() == null, ResultCode.INVALID_PARAMS,
                "只有未上架 / 在途 LPN 可以上架，已上架 LPN 请走库位转移");
        Location target = checkTargetLocation(param.getTargetLocationId(), before.getWarehouseId(), true);

        StockProcessor.ChangeDTO result = applyChange(context, before, ChangeReq.builder()
                .delta(QtyDelta.of(ZERO, ZERO, ZERO, ZERO))
                .locationId(target.getId()).locationCode(target.getCode())
                .record(RecordReq.builder()
                        .bizType(StockBizType.PUTAWAY).direction(Direction.NONE).changeQty(nvl(before.getTotalQty()))
                        .targetLocationId(target.getId()).targetLocationCode(target.getCode())
                        .sourceType(param.getSourceType()).sourceId(param.getSourceId()).sourceItemId(param.getSourceItemId())
                        .relatedOrderNo(param.getRelatedOrderNo()).reason(param.getReason()).remark(param.getRemark())
                        .build())
                .build());
        return ProcessResult.success(result);
    }

    @Data
    public static class Param {
        Integer version;
        Long targetLocationId;
        SourceType sourceType;
        Long sourceId;
        Long sourceItemId;
        String relatedOrderNo;
        String reason;
        String remark;
    }
}
