package io.zz.wms.outbound.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.outbound.dao.CheckTaskMapper;
import io.zz.wms.outbound.dao.OutboundItemMapper;
import io.zz.wms.outbound.dao.OutboundOrderMapper;
import io.zz.wms.outbound.dao.PickTaskMapper;
import io.zz.wms.outbound.domain.CheckTask;
import io.zz.wms.outbound.domain.OutboundItem;
import io.zz.wms.outbound.domain.OutboundOrder;
import io.zz.wms.outbound.domain.OutboundOrder.OutboundStatus;
import io.zz.wms.outbound.domain.PickTask;
import io.zz.wms.outbound.domain.PickTask.PickStatus;
import io.zz.wms.outbound.event.inner.OutboundEventCode;
import io.zz.wms.outbound.processor.OutboundProcessor;
import io.zz.wms.outbound.service.OutboundService;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/** 出库处理器基类：只放单据 / 任务重载、进度推进、状态推进与事件等所有动作共用的基础设施。 */
public abstract class AbstractOutboundProcessor implements OutboundProcessor {

    protected static final BigDecimal ZERO = BigDecimal.ZERO;

    protected final OutboundService outboundService;
    protected final OutboundOrderMapper outboundOrderMapper;
    protected final OutboundItemMapper outboundItemMapper;
    protected final PickTaskMapper pickTaskMapper;
    protected final CheckTaskMapper checkTaskMapper;
    protected final StockRecordMapper stockRecordMapper;
    protected final EventProducer eventProducer;

    protected AbstractOutboundProcessor(OutboundService outboundService,
                                        OutboundOrderMapper outboundOrderMapper,
                                        OutboundItemMapper outboundItemMapper,
                                        PickTaskMapper pickTaskMapper,
                                        CheckTaskMapper checkTaskMapper,
                                        StockRecordMapper stockRecordMapper,
                                        EventProducer eventProducer) {
        this.outboundService = outboundService;
        this.outboundOrderMapper = outboundOrderMapper;
        this.outboundItemMapper = outboundItemMapper;
        this.pickTaskMapper = pickTaskMapper;
        this.checkTaskMapper = checkTaskMapper;
        this.stockRecordMapper = stockRecordMapper;
        this.eventProducer = eventProducer;
    }

    protected OutboundService.OutboundOrderDTO requireOrder(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "出库单 id 不能为空");
        return outboundService.list(OutboundService.ListReq.builder().id(id).build()).stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("出库单不存在"));
    }

    /** 子表入口必须先经父单校验归属，避免跨租户越权。 */
    protected OutboundItem requireItem(Long orderId, Long itemId) {
        Zssert.checkNonNull(itemId, ResultCode.INVALID_PARAMS, "出库明细 id 不能为空");
        OutboundItem item = outboundItemMapper.selectOne(Wrappers.<OutboundItem>lambdaQuery()
                .eq(OutboundItem::getId, itemId)
                .eq(OutboundItem::getOrderId, orderId));
        Zssert.checkNonNull(item, ResultCode.ENTITY_NOT_FOUND, "出库明细不存在");
        return item;
    }

    protected PickTask requirePickTask(Long orderId, Long taskId) {
        Zssert.checkNonNull(taskId, ResultCode.INVALID_PARAMS, "拣货任务 id 不能为空");
        PickTask task = pickTaskMapper.selectOne(Wrappers.<PickTask>lambdaQuery()
                .eq(PickTask::getId, taskId)
                .eq(PickTask::getOutboundOrderId, orderId));
        Zssert.checkNonNull(task, ResultCode.ENTITY_NOT_FOUND, "拣货任务不存在");
        return task;
    }

    protected CheckTask requireCheckTask(Long orderId, Long taskId) {
        Zssert.checkNonNull(taskId, ResultCode.INVALID_PARAMS, "复核任务 id 不能为空");
        CheckTask task = checkTaskMapper.selectOne(Wrappers.<CheckTask>lambdaQuery()
                .eq(CheckTask::getId, taskId)
                .eq(CheckTask::getOutboundOrderId, orderId));
        Zssert.checkNonNull(task, ResultCode.ENTITY_NOT_FOUND, "复核任务不存在");
        return task;
    }

    protected void checkVersion(OutboundOrder order, Integer expected) {
        if (expected == null) {
            return;
        }
        Zssert.check(Objects.equals(order.getVersion(), expected), ResultCode.INVALID_PARAMS,
                "出库单已被他人修改，请刷新后重试");
    }

    /** CAS 推进状态并重载：失败即抛异常，事务回滚此前的所有库存作业。 */
    protected OutboundService.OutboundOrderDTO changeStatusAndReload(
            OutboundService.OutboundOrderDTO before, OutboundStatus status, WebOperator operator) {
        int updated = outboundOrderMapper.update(Wrappers.<OutboundOrder>lambdaUpdate()
                .eq(OutboundOrder::getId, before.getId())
                .eq(OutboundOrder::getVersion, before.getVersion())
                .set(OutboundOrder::getStatus, status)
                .set(OutboundOrder::getVersion, before.getVersion() + 1)
                .set(OutboundOrder::getModifier, operator.getOperatorName())
                .set(OutboundOrder::getModifierId, operator.getOperatorId()));
        Zssert.check(updated > 0, ResultCode.INVALID_PARAMS, "出库单已被他人修改，请刷新后重试");
        return requireOrder(before.getId());
    }

    protected void publishStatus(OutboundService.OutboundOrderDTO before,
                                 OutboundService.OutboundOrderDTO after, WebOperator operator) {
        eventProducer.send(OutboundEventCode.OUTBOUND_ORDER_STATUS_CHANGED, CoreUpsertedPayload.builder()
                .refType(Log.RefType.OUTBOUND_ORDER.name())
                .refId(after.getId())
                .newValue(after)
                .oldValue(before)
                .operator(operator)
                .build());
    }

    /** 累加明细作业进度（非库存余额），version CAS；与库存动作同事务。 */
    protected void addItemProgress(OutboundItem item, BigDecimal pickedDelta,
                                   BigDecimal checkedDelta, WebOperator operator) {
        int updated = outboundItemMapper.update(Wrappers.<OutboundItem>lambdaUpdate()
                .eq(OutboundItem::getId, item.getId())
                .eq(OutboundItem::getOrderId, item.getOrderId())
                .eq(OutboundItem::getVersion, item.getVersion())
                .set(OutboundItem::getPickedQty, nvl(item.getPickedQty()).add(nvl(pickedDelta)))
                .set(OutboundItem::getCheckedQty, nvl(item.getCheckedQty()).add(nvl(checkedDelta)))
                .set(OutboundItem::getVersion, item.getVersion() + 1)
                .set(OutboundItem::getModifier, operator.getOperatorName())
                .set(OutboundItem::getModifierId, operator.getOperatorId()));
        Zssert.check(updated > 0, ResultCode.INVALID_PARAMS, "出库明细已被他人修改，请刷新后重试");
    }

    protected boolean allPicked(Long orderId) {
        List<PickTask> tasks = pickTaskMapper.selectList(Wrappers.<PickTask>lambdaQuery()
                .eq(PickTask::getOutboundOrderId, orderId)
                .ne(PickTask::getStatus, PickStatus.CANCELLED)
                .last("limit 10000"));
        return !tasks.isEmpty() && tasks.stream().allMatch(e -> e.getStatus() == PickStatus.PICKED);
    }

    protected boolean allChecked(Long orderId) {
        List<CheckTask> tasks = checkTaskMapper.selectList(Wrappers.<CheckTask>lambdaQuery()
                .eq(CheckTask::getOutboundOrderId, orderId)
                .ne(CheckTask::getStatus, CheckTask.CheckTaskStatus.CANCELLED)
                .last("limit 10000"));
        return !tasks.isEmpty() && tasks.stream().allMatch(e -> e.getStatus() == CheckTask.CheckTaskStatus.PASSED);
    }

    /** 按流水聚合本单净锁定量：ORDER_RESERVE 增加，ORDER_RELEASE / ORDER_SHIP 减少。 */
    protected BigDecimal netLocked(Long orderId) {
        List<StockRecord> records = stockRecordMapper.selectList(Wrappers.<StockRecord>lambdaQuery()
                .eq(StockRecord::getSourceType, StockRecord.SourceType.OUTBOUND)
                .eq(StockRecord::getSourceId, orderId)
                .in(StockRecord::getBizType, List.of(StockBizType.ORDER_RESERVE,
                        StockBizType.ORDER_RELEASE, StockBizType.ORDER_SHIP))
                .last("limit 10000"));
        BigDecimal locked = ZERO;
        for (StockRecord record : records) {
            BigDecimal qty = nvl(record.getChangeQty());
            if (record.getBizType() == StockBizType.ORDER_RESERVE) {
                locked = locked.add(qty);
            } else {
                locked = locked.subtract(qty);
            }
        }
        return locked;
    }

    protected static BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }
}
