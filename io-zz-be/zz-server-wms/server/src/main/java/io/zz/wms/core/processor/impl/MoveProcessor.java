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
import java.util.Objects;

/** 库位转移：只改 LPN 库位字段，四个数量与冻结单完全不动，记 NONE 流水。 */
@Component
public class MoveProcessor extends AbstractStockProcessor {

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Lpn before = context.requireLpn();
        checkLpnVersion(before, param.getVersion());
        Zssert.checkNonNull(before.getLocationId(), ResultCode.INVALID_PARAMS,
                "未上架 LPN 不能转移，请先上架");
        Location target = checkTargetLocation(param.getTargetLocationId(), before.getWarehouseId(), true);
        Zssert.check(!Objects.equals(target.getId(), before.getLocationId()), ResultCode.INVALID_PARAMS,
                "目标库位与当前库位相同");

        StockProcessor.ChangeDTO result = applyChange(context, before, ChangeReq.builder()
                .delta(QtyDelta.of(ZERO, ZERO, ZERO, ZERO))
                .locationId(target.getId()).locationCode(target.getCode())
                .record(RecordReq.builder()
                        .bizType(StockBizType.LOCATION_MOVE).direction(Direction.NONE).changeQty(nvl(before.getTotalQty()))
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
