package io.zz.wms.core.processor.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.core.domain.Location;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord.Direction;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.processor.StockProcessorSupport;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Objects;

/** 库位转移：只改 LPN 库位字段，四个数量与冻结单完全不动，记 NONE 流水。 */
@Component
public class MoveProcessor extends AbstractStockProcessor {

    public MoveProcessor(StockProcessorSupport support) {
        super(support);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Lpn before = context.requireLpn();
        support.checkLpnVersion(before, param.getVersion());
        Zssert.checkNonNull(before.getLocationId(), ResultCode.INVALID_PARAMS,
                "未上架 LPN 不能转移，请先上架");
        Location target = support.checkTargetLocation(param.getTargetLocationId(), before.getWarehouseId(), true);
        Zssert.check(!Objects.equals(target.getId(), before.getLocationId()), ResultCode.INVALID_PARAMS,
                "目标库位与当前库位相同");

        StockProcessor.ChangeDTO result = support.applyChange(context, before,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                target.getId(), target.getCode(),
                StockBizType.LOCATION_MOVE, Direction.NONE, support.nvl(before.getTotalQty()),
                target.getId(), target.getCode(),
                param.getSourceType(), param.getSourceId(), param.getSourceItemId(),
                param.getRelatedOrderNo(), param.getReason(), param.getRemark(), null, null);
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
