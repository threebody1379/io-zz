package io.zz.ecs.order.job;

import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.processor.order.OrderProcessor;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.web.WebOperator;
import io.zz.support.redis.job.JobResult;
import io.zz.support.redis.job.JobWatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 订单超时关单任务。
 * <p>
 * 扫描 {@code PENDING / PARTIAL_PAID} 且 {@code expire_time} 已过期的订单，逐单走 {@code CANCEL}：
 * 关闭未支付的支付单 + 置订单为已取消。复用取消动作以保证「订单与支付单状态一致」的口径唯一。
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
                orderService.process(OrderService.ProcessReq.builder()
                        .action(OrderProcessor.Action.CANCEL)
                        .id(order.getId())
                        .params(Map.of("reason", "超时未支付自动关闭"))
                        .operator(WebOperator.SYS)
                        .build());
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
}
