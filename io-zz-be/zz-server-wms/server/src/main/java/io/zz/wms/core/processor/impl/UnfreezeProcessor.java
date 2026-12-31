package io.zz.wms.core.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockFreeze;
import io.zz.wms.core.domain.StockFreeze.FreezeStatus;
import io.zz.wms.core.domain.StockRecord.Direction;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockFreezeService;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/** 解冻：本单未释放额度内 frozen → available，支持部分解冻，冻结单 CAS 与 LPN CAS 同事务。 */
@Component
public class UnfreezeProcessor extends AbstractStockProcessor {

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        StockFreeze freeze = requireFreeze(param.getFreezeId());
        BigDecimal qty = positive(param.getQty(), "解冻数量");
        int expected = versionOf(freeze, param.getVersion());
        BigDecimal remaining = nvl(freeze.getFreezeQty()).subtract(nvl(freeze.getReleasedQty()));
        Zssert.check(qty.compareTo(remaining) <= 0, ResultCode.INVALID_PARAMS, "解冻数量超过冻结单剩余额度");

        BigDecimal released = nvl(freeze.getReleasedQty()).add(qty);
        FreezeStatus status = released.compareTo(freeze.getFreezeQty()) >= 0
                ? FreezeStatus.RELEASED : FreezeStatus.PARTIAL_RELEASED;
        int updated = updateFreeze(freeze, expected, released, status, context.getOperator());
        Zssert.check(updated == 1, ResultCode.INVALID_PARAMS, "冻结单已被他人修改，请刷新后重试");

        Lpn before = requireLpn(freeze.getLpnId());
        String reason = param.getReason() == null ? freeze.getReason() : param.getReason();
        StockProcessor.ChangeDTO result = applyChange(context, before, ChangeReq.builder()
                .delta(QtyDelta.of(qty, ZERO, qty.negate(), ZERO))
                .locationId(before.getLocationId()).locationCode(before.getLocationCode())
                .record(RecordReq.builder()
                        .bizType(StockBizType.UNFREEZE).direction(Direction.NONE).changeQty(qty)
                        .sourceType(param.getSourceType()).sourceId(param.getSourceId()).sourceItemId(param.getSourceItemId())
                        .relatedOrderNo(freeze.getRelatedOrderNo()).reason(reason).remark(param.getRemark())
                        .freezeId(freeze.getId()).freezeNo(freeze.getCode())
                        .build())
                .build());

        StockFreezeService.StockFreezeDTO after = fromFreeze(reloadFreeze(freeze.getId()));
        publishFreeze(freeze, after, context.getOperator());
        return ProcessResult.success(result.toBuilder().freeze(after).build());
    }

    private StockFreeze requireFreeze(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "冻结单 id 不能为空");
        StockFreeze freeze = stockFreezeMapper.selectById(id);
        Zssert.checkNonNull(freeze, ResultCode.ENTITY_NOT_FOUND, "冻结单不存在");
        return freeze;
    }

    private int versionOf(StockFreeze freeze, Integer expected) {
        Integer current = freeze.getVersion();
        Zssert.checkNonNull(current, ResultCode.INVALID_PARAMS, "数据缺少版本号，请刷新后重试");
        if (expected != null) {
            Zssert.check(Objects.equals(current, expected), ResultCode.INVALID_PARAMS,
                    "版本冲突，请刷新后重试");
        }
        return current;
    }

    private int updateFreeze(StockFreeze freeze, Integer expected, BigDecimal released,
                             FreezeStatus status, WebOperator operator) {
        return stockFreezeMapper.update(Wrappers.<StockFreeze>lambdaUpdate()
                .eq(StockFreeze::getId, freeze.getId())
                .eq(StockFreeze::getVersion, expected)
                .set(StockFreeze::getReleasedQty, released)
                .set(StockFreeze::getStatus, status)
                .set(StockFreeze::getReleaseTime,
                        status == FreezeStatus.RELEASED ? LocalDateTime.now() : null)
                .set(StockFreeze::getVersion, expected + 1)
                .set(StockFreeze::getModifier, operator.getOperatorName())
                .set(StockFreeze::getModifierId, operator.getOperatorId()));
    }

    private StockFreeze reloadFreeze(Long id) {
        return stockFreezeMapper.selectById(id);
    }

    private Lpn requireLpn(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "LPN id 不能为空");
        Lpn lpn = lpnMapper.selectById(id);
        Zssert.checkNonNull(lpn, ResultCode.ENTITY_NOT_FOUND, "LPN 不存在");
        return lpn;
    }

    @Data
    public static class Param {
        Long freezeId;
        BigDecimal qty;
        /** 冻结单期望版本 */
        Integer version;
        SourceType sourceType;
        Long sourceId;
        Long sourceItemId;
        String reason;
        String remark;
    }
}
