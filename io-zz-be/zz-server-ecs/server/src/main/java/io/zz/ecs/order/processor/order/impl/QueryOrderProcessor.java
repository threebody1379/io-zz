package io.zz.ecs.order.processor.order.impl;

import io.zz.ecs.order.entity.Order;
import io.zz.ecs.order.processor.order.AbstractOrderProcessor;
import io.zz.ecs.order.processor.order.OrderProcessor;
import io.zz.ecs.order.service.OrderLogService;
import io.zz.ecs.order.service.OrderPayService;
import io.zz.ecs.order.service.OrderService;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.processor.PayOrderProcessor;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.support.common.web.WebOperator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 主动查单：把订单关联的支付单状态与支付中心对齐，并补做回写。
 * <p>
 * 解决两类场景：回调丢失 / 事件延迟导致订单一直停在「待支付」，以及用户支付中（USER_PAYING）
 * 单据渠道已扣款但本地未感知。逐笔对支付单发起支付中心查单，成功后对成功收款触发订单回写。
 * <p>
 * 本动作只「对账 + 补回写」，不改变订单状态（状态推进由 {@link OrderPayService#handlePaid} 负责），
 * 因此比 {@code /order/process} 的其它交易动作更安全，可放心由运营 / 用户反复点击。
 */
@Slf4j
@Component("orderQueryOrderProcessor")
public class QueryOrderProcessor extends AbstractOrderProcessor {

    private final PayOrderService payOrderService;
    private final PayOrderQueryService payOrderQueryService;
    private final OrderPayService orderPayService;

    public QueryOrderProcessor(OrderService orderService, OrderLogService orderLogService,
                              PayOrderService payOrderService, PayOrderQueryService payOrderQueryService,
                              OrderPayService orderPayService) {
        super(orderService, orderLogService);
        this.payOrderService = payOrderService;
        this.payOrderQueryService = payOrderQueryService;
        this.orderPayService = orderPayService;
    }

    @Override
    public OrderProcessor.ProcessResult process(OrderProcessor.ProcessContext context) {
        context.check();
        OrderService.OrderDTO order = context.requireOrder();

        // 该订单下的所有支付单（含已关闭 / 失败），逐笔向支付中心查单，保证状态收敛
        List<PayOrderQueryService.PayOrderDTO> pays = payOrderQueryService.list(PayOrderQueryService.ListReq.builder()
                .bizType(OrderPayService.BIZ_TYPE_ORDER)
                .bizNo(order.getOrderNo())
                .limitSize(50)
                .build());

        int synced = 0;
        for (PayOrderQueryService.PayOrderDTO pay : pays) {
            try {
                // 向支付中心查单：INIT / PAYING 状态不变，USER_PAYING / 渠道已扣款的会补单或撤销
                payOrderService.process(PayOrderService.ProcessReq.builder()
                        .action(PayOrderProcessor.Action.QUERY)
                        .id(pay.getId())
                        .operator(context.getOperator())
                        .build());
                PayOrderQueryService.PayOrderDTO refreshed = payOrderQueryService.list(
                                PayOrderQueryService.ListReq.builder()
                                        .id(pay.getId())
                                        .limitSize(1)
                                        .build())
                        .stream().findFirst().orElse(pay);
                // 查到已支付：补做订单回写（幂等，重复投递 / 重复点击不会重复记账）
                if (refreshed.getStatus() == PayOrder.Status.SUCCESS) {
                    orderPayService.handlePaid(refreshed.getPayNo());
                    synced++;
                }
            } catch (Exception e) {
                log.warn("订单查单失败: orderNo={}, payNo={}", order.getOrderNo(), pay.getPayNo(), e);
            }
        }

        OrderService.OrderDTO reloaded = orderService.list(OrderService.ListReq.builder()
                        .id(order.getId())
                        .limitSize(1)
                        .build())
                .stream().findFirst()
                .orElse(order);
        log.info("订单主动查单完成: orderNo={}, pays={}, synced={}", order.getOrderNo(), pays.size(), synced);
        return OrderProcessor.ProcessResult.success(reloaded, Map.of("synced", synced));
    }
}
