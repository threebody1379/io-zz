package io.zz.ecs.order.job;

import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor;
import io.zz.ecs.order.processor.order.OrderProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.web.WebOperator;
import io.zz.support.redis.job.JobResult;
import io.zz.support.redis.job.JobWatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * 订单超时关单任务。
 * <p>
 * 扫描 {@code PENDING / PARTIAL_PAID} 且 {@code expire_time} 已过期的订单，逐单走 {@code CANCEL}：
 * 关闭未支付的支付单 + 生成 CANCEL 售后单 + 置订单为已取消。复用取消动作保证口径唯一。
 * <p>
 * 取消动作只建单不审核（审核 / 实际退款属于售后动作层），系统关单没有人工介入，
 * 因此这里显式调用售后动作层的 APPROVE；已收过定金的再调 REFUND 完成出款，
 * 保证「订单 CANCELLED + 售后单闭环」在无人值守场景下依然成立。
 * <p>
 * 与支付侧 {@code PayOrderExpireJob} 互补：支付侧关的是支付单，本任务关的是订单；
 * 分布式锁保证多实例同时只有一个在跑，单笔失败不影响其余。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderExpireJob {

    /** 单次巡检处理上限 */
    private static final int BATCH_SIZE = 200;

    private final OrderService orderService;
    private final OrderAfterSaleService afterSaleService;

    @JobWatcher(name = "order-close-expired", fixedDelay = 300, initialDelay = 120,
            lockLeaseTime = 600, timeUnit = TimeUnit.SECONDS)
    public JobResult closeExpired() {
        LocalDateTime now = LocalDateTime.now();
        List<OrderService.OrderDTO> expired = orderService.list(OrderService.ListReq.builder()
                .statuses(EnumSet.of(Order.Status.PENDING, Order.Status.PARTIAL_PAID))
                .expireTimeBefore(now)
                .orderByAsc(List.of(Order::getId))
                .limitSize(BATCH_SIZE)
                .build());

        int closed = 0;
        for (OrderService.OrderDTO order : expired) {
            try {
                OrderProcessor.ProcessResult result = orderService.process(OrderService.ProcessReq.builder()
                        .action(OrderProcessor.Action.CANCEL)
                        .id(order.getId())
                        .params(Map.of("reason", "超时未支付自动关闭"))
                        .operator(WebOperator.SYS)
                        .build());
                advanceAfterSale(result, order);
                closed++;
            } catch (Exception e) {
                log.warn("订单超时关单失败: orderNo={}", order.getOrderNo(), e);
            }
        }
        log.info("订单超时关单完成: closed={}, expired={}", closed, expired.size());
        return JobResult.builder()
                .status(JobLogVO.Status.SUCCESS)
                .results(Map.of("closed", closed, "expired", expired.size()))
                .build();
    }

    /** 系统自动推进取消售后单：审核通过（未付款自动完成），已收定金则继续发起退款。 */
    private void advanceAfterSale(OrderProcessor.ProcessResult result, OrderService.OrderDTO order) {
        Object idValue = result.getData() == null ? null : result.getData().get("afterSaleId");
        if (!(idValue instanceof Number afterSaleId)) {
            return;
        }
        afterSaleService.process(OrderAfterSaleService.ProcessReq.builder()
                .action(OrderAfterSaleProcessor.Action.APPROVE)
                .id(afterSaleId.longValue())
                .params(Map.of("auditRemark", "超时关单自动审核"))
                .operator(WebOperator.SYS)
                .build());
        boolean paid = Optional.ofNullable(order.getPaidAmount()).orElse(BigDecimal.ZERO).signum() > 0;
        if (paid) {
            afterSaleService.process(OrderAfterSaleService.ProcessReq.builder()
                    .action(OrderAfterSaleProcessor.Action.REFUND)
                    .id(afterSaleId.longValue())
                    .params(Map.of("reason", "超时未支付自动关闭，退还已收定金"))
                    .operator(WebOperator.SYS)
                    .build());
        }
    }
}
