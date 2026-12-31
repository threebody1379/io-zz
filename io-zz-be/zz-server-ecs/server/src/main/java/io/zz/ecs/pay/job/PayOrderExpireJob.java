package io.zz.ecs.pay.job;

import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.processor.PayOrderProcessor;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.web.WebOperator;

import java.util.Map;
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
 * 过期支付单收尾任务。
 * <p>
 * INIT / PAYING 过期单直接关单（否则渠道侧会堆着可继续支付的二维码）；
 * USER_PAYING 过期单渠道可能已扣款，必须先查单确认，再决定补单还是撤销。
 * <p>
 * 与 {@link PayUserPayingPollJob} 互补：那边只处理有效期内的单据，过期单全部由这里兜底。
 * 依赖启动类的 {@code @EnableScheduling}；分布式锁保证多实例同时只有一个在跑。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayOrderExpireJob {

    /** 单次巡检处理上限 */
    private static final int BATCH_SIZE = 200;

    private final PayOrderService payOrderService;
    /** 候选单查询只走查询接口 */
    private final PayOrderQueryService payOrderQueryService;

    /**
     * 每 5 分钟扫一批：主扫二维码超时后不关单会导致渠道侧堆积待支付单。
     */
    @JobWatcher(name = "pay-close-expired", fixedDelay = 300, initialDelay = 120,
            lockLeaseTime = 600, timeUnit = TimeUnit.SECONDS)
    public JobResult closeExpired() {
        LocalDateTime now = LocalDateTime.now();

        // 未支付：直接关单
        List<PayOrderQueryService.PayOrderDTO> expired = payOrderQueryService.list(PayOrderQueryService.ListReq.builder()
                .statuses(EnumSet.of(PayOrder.Status.INIT, PayOrder.Status.PAYING))
                .expireTimeBefore(now)
                .orderByAsc(List.of(PayOrder::getId))
                .limitSize(BATCH_SIZE)
                .build());
        // 用户支付中：不能直接关单，先查单确认，再补单或撤销
        List<PayOrderQueryService.PayOrderDTO> waiting = payOrderQueryService.list(PayOrderQueryService.ListReq.builder()
                .status(PayOrder.Status.USER_PAYING)
                .expireTimeBefore(now)
                .orderByAsc(List.of(PayOrder::getId))
                .limitSize(BATCH_SIZE)
                .build());

        int closed = 0;
        // 逐单处理：单笔失败不影响其余，避免整批中断
        for (PayOrderQueryService.PayOrderDTO order : expired) {
            try {
                payOrderService.process(PayOrderService.ProcessReq.builder()
                        .action(PayOrderProcessor.Action.CLOSE)
                        .id(order.getId())
                        .params(Map.of("remark", "超时自动关单"))
                        .operator(WebOperator.SYS)
                        .build());
                closed++;
            } catch (Exception e) {
                log.warn("过期支付单关单失败: payNo={}", order.getPayNo(), e);
            }
        }
        for (PayOrderQueryService.PayOrderDTO order : waiting) {
            try {
                PayOrderQueryService.PayOrderDTO confirmed = payOrderService.process(PayOrderService.ProcessReq.builder()
                        .action(PayOrderProcessor.Action.QUERY)
                        .id(order.getId())
                        .operator(WebOperator.SYS)
                        .build()).getOrder();
                // 查单补单成功：渠道确实已扣款，此时撤销会造成账实不符
                if (!confirmed.getStatus().isWaitConfirm()) {
                    continue;
                }
                payOrderService.process(PayOrderService.ProcessReq.builder()
                        .action(PayOrderProcessor.Action.REVERSE)
                        .id(order.getId())
                        .params(Map.of("remark", "用户支付超时自动撤销"))
                        .operator(WebOperator.SYS)
                        .build());
                closed++;
            } catch (Exception e) {
                log.warn("用户支付中超时单撤销失败: payNo={}", order.getPayNo(), e);
            }
        }
        log.info("过期支付单收尾完成: closed={}, expired={}, waiting={}",
                closed, expired.size(), waiting.size());
        return JobResult.builder()
                .status(JobLogVO.Status.SUCCESS)
                .results(Map.of("closed", closed, "expired", expired.size(), "waiting", waiting.size()))
                .build();
    }
}
