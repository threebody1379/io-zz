package io.zz.ecs.pay.event.inner.handler;

import io.zz.ecs.pay.entity.PayRefund;
import io.zz.ecs.pay.event.inner.PayEventCode;
import io.zz.ecs.pay.event.inner.payload.PayRefundUpsertedPayload;
import io.zz.ecs.pay.processor.PayOrderProcessor;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.ecs.pay.service.PayRefundQueryService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 退款单自动出款：收到退款单 UPSERTED 事件，若为「新建」且状态仍为 INIT，则自动执行退款
 * （{@code PayOrderProcessor.Action.REFUND_EXECUTE}），调用方无需再手工调 /refund/execute。
 * <p>
 * 约束与边界：
 * <ul>
 *     <li>只处理 {@code oldValue == null} 的新建事件：执行退款自身会再次触发 UPSERTED（oldValue 非空），
 *         不会形成循环；失败单也不会被自动无限重试，重试由人工 / 补偿任务调用 /refund/execute；</li>
 *     <li>事件在业务事务提交后投递，handler 里重新加载退款单，状态可能已被并发动作推进，
 *         执行动作自身会校验状态并加支付单行锁，重复投递只会有一次真正出款；</li>
 *     <li>handler 内部吞掉异常，避免 MQ 无意义重投；失败原因已由退款动作落库为 FAILED 并留请求日志；</li>
 *     <li>{@code pay.refund.auto-execute=false} 可关闭自动出款，改由外部显式调用。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayRefundExecuteHandler {
    private final EventConsumer eventConsumer;
    private final PayOrderService payOrderService;

    @Value("${pay.refund.auto-execute:true}")
    private boolean autoExecute;

    public void onRefundUpserted(Event event, EventConsumer.Context context) {
        if (!autoExecute) {
            return;
        }
        PayRefundUpsertedPayload payload = event.normalize(PayRefundUpsertedPayload.class);
        PayRefundQueryService.PayRefundDTO refund = payload.getNewValue();
        // 只处理新建事件：状态流转事件由退款动作自身驱动，不能再次触发自动执行
        if (payload.getOldValue() != null || refund == null) {
            return;
        }
        if (refund.getStatus() != PayRefund.Status.INIT) {
            log.info("退款单新建事件状态非待退款，跳过自动执行: refundNo={}, status={}",
                    refund.getRefundNo(), refund.getStatus());
            return;
        }

        log.info("退款单新建，自动执行退款: refundNo={}, payNo={}", refund.getRefundNo(), refund.getPayNo());
        try {
            payOrderService.process(PayOrderService.ProcessReq.builder()
                    .action(PayOrderProcessor.Action.REFUND_EXECUTE)
                    .params(Map.of("refundNo", refund.getRefundNo()))
                    .operator(WebOperator.SYS)
                    .build());
        } catch (Exception e) {
            // 重复投递 / 并发推进等场景会在此被吞掉，真正出款结果以退款单状态为准
            log.warn("退款单自动执行失败，可通过 /pay/order/process(action=REFUND_EXECUTE) 补偿: refundNo={}",
                    refund.getRefundNo(), e);
        }
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(PayEventCode.PAY_REFUND_UPSERTED, this::onRefundUpserted,
                "onRefundUpserted@PayRefundExecuteHandler");
    }
}
