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
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 用户支付中（USER_PAYING）轮询任务。
 * <p>
 * 被扫支付返回 USER_PAYING 后渠道回调可能丢失，这里主动查单确认：
 * 渠道已扣款则补单，超过等待阈值仍未完成则撤销渠道单据，避免用户输密成功后被重复扣款。
 * <p>
 * 只处理仍在有效期内的单据，过期单由 {@link PayOrderExpireJob} 收尾。
 * 依赖启动类的 {@code @EnableScheduling}；分布式锁保证多实例同时只有一个在跑。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayUserPayingPollJob {

    /** 用户支付中超过该时长仍未完成即撤销（付款码支付用户输密一般 5 分钟超时） */
    private static final long USER_PAYING_REVERSE_MINUTES = 5L;
    /** 单次巡检处理上限 */
    private static final int BATCH_SIZE = 200;

    private final PayOrderService payOrderService;
    /** 候选单查询只走查询接口 */
    private final PayOrderQueryService payOrderQueryService;

    /**
     * 每 30 秒扫一批：查单确认成功则补单，超过等待阈值仍未完成则撤销渠道单据。
     */
    @JobWatcher(name = "pay-user-paying-poll", fixedDelay = 30, initialDelay = 60, timeUnit = TimeUnit.SECONDS)
    public JobResult pollUserPaying() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime reverseBefore = now.minusMinutes(USER_PAYING_REVERSE_MINUTES);

        // 只扫「已进入支付中一段时间」的在有效期单据：刚进入的不打断，过期单由 PayOrderExpireJob 收尾
        List<PayOrderQueryService.PayOrderDTO> waiting = payOrderQueryService.list(PayOrderQueryService.ListReq.builder()
                .status(PayOrder.Status.USER_PAYING)
                .expireTimeAfter(now)
                .createTimeEnd(reverseBefore)
                .orderByAsc(List.of(PayOrder::getId))
                .limitSize(BATCH_SIZE)
                .build());

        int handled = 0;
        for (PayOrderQueryService.PayOrderDTO order : waiting) {
            try {
                // 查单确认：渠道可能已扣款而回调丢失，此时补单而不是撤销
                PayOrderQueryService.PayOrderDTO confirmed = payOrderService.process(PayOrderService.ProcessReq.builder()
                        .action(PayOrderProcessor.Action.QUERY)
                        .id(order.getId())
                        .operator(WebOperator.SYS)
                        .build()).getOrder();
                if (confirmed.getStatus().isWaitConfirm()) {
                    // 仍是用户支付中且已超过等待阈值：撤销渠道单据，避免用户输密成功后被重复扣款
                    payOrderService.process(PayOrderService.ProcessReq.builder()
                            .action(PayOrderProcessor.Action.REVERSE)
                            .id(order.getId())
                            .params(Map.of("remark", "用户支付超时自动撤销"))
                            .operator(WebOperator.SYS)
                            .build());
                }
                handled++;
            } catch (Exception e) {
                log.warn("用户支付中轮询处理失败: payNo={}", order.getPayNo(), e);
            }
        }
        if (!waiting.isEmpty()) {
            log.info("用户支付中轮询完成: handled={}/{}", handled, waiting.size());
        }
        return JobResult.builder()
                .status(JobLogVO.Status.SUCCESS)
                .results(Map.of("handled", handled))
                .build();
    }
}
