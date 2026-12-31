package io.zz.ecs.tms.event.inner.handler;

import io.zz.ecs.tms.entity.ExpressOrder;
import io.zz.ecs.tms.event.inner.TmsEventCode;
import io.zz.ecs.tms.event.inner.payload.ExpressOrderUpsertedPayload;
import io.zz.ecs.tms.service.ExpressOrderService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/**
 * 物流单变更事件：新建的待发货单自动触发发货取号（由承运商 provider 完成）。
 * <p>
 * 事件在事务提交后异步投递（{@code TransactionUtils.afterCommit} + 独立消费线程），因此这里调
 * dispatch 会开启新事务，不会与建单事务嵌套；dispatch 回写走 upsert 产生二次事件，彼时单上已有
 * tracking_no 且状态为 IN_TRANSIT，被下面的条件挡住，事件链自然终止。
 * <p>
 * 不区分承运商类型（SF / MOCK 一律自动下单），也不关心建单来源：履约流程或管理端只要调
 * {@code ExpressOrderService.upsert} 新建待发货单，都会由本 handler 驱动发货。
 * <p>
 * 幂等：MQ 可能重复投递，触发前按库中当前状态复核；消费失败向上抛出由框架重试，
 * 重试时已发货的单会直接跳过。handler 别名固定格式 "onEvent@ExpressOrderHandler"。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExpressOrderHandler {
    private final EventConsumer eventConsumer;
    private final ExpressOrderService expressOrderService;

    public void onEvent(Event event, EventConsumer.Context context) {
        ExpressOrderUpsertedPayload payload = event.normalize(ExpressOrderUpsertedPayload.class);
        ExpressOrderService.ExpressOrderDTO newValue = payload == null ? null : payload.getNewValue();
        if (newValue == null) {
            return;
        }
        log.info("tms express order upserted: expressOrderNo={}", newValue.getExpressOrderNo());
        // 只在「新建 + 待发货 + 未取号」时自动发货：更新单据不能触发向承运商重复下单。
        // 建单时不要传 status / trackingNo，交给这里统一取号；已手工填单号或明确非待发货的单不接管
        if (payload.getOldValue() != null || newValue.getId() == null
                || newValue.getStatus() != ExpressOrder.Status.PENDING
                || StringUtils.isNotBlank(newValue.getTrackingNo())) {
            return;
        }

        Long expressOrderId = newValue.getId();
        try {
            // 以库中当前状态复核，避免重复投递 / 并发消费时重复下单
            ExpressOrderService.ExpressOrderDTO current = expressOrderService.list(
                            ExpressOrderService.ListReq.builder()
                                    .id(expressOrderId)
                                    .limitSize(1)
                                    .build())
                    .stream().findFirst().orElse(null);
            if (current == null || current.getStatus() != ExpressOrder.Status.PENDING
                    || StringUtils.isNotBlank(current.getTrackingNo())) {
                return;
            }
            expressOrderService.dispatch(ExpressOrderService.DispatchReq.builder()
                    .expressOrderId(expressOrderId)
                    .operator(WebOperator.SYS)
                    .build());
        } catch (Exception e) {
            log.error("快递单自动发货失败: expressOrderNo={}", newValue.getExpressOrderNo(), e);
            throw e;
        }
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(TmsEventCode.TMS_EXPRESS_ORDER_UPSERTED, this::onEvent,
                "onEvent@ExpressOrderHandler");
    }
}
