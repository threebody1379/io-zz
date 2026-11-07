package io.zz.ecs.order.processor.aftersale.exchange;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor;
import io.zz.ecs.order.processor.aftersale.common.AfterSaleWriter;
import io.zz.ecs.order.service.OrderAfterSaleService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 换货发货：RETURNED → EXCHANGING → COMPLETED，仅换货类型可用（属于换货流程包的专属动作）。
 * <p>
 * 先由 {@link ExchangeAfterSaleFlow} 确认审核阶段生成的免支付换货单已支付（触发既有履约链路发出新货），
 * 再回写换货物流与发出时间，最后完成售后单。换货单未生成时直接拒绝，
 * 避免出现「售后完成但没有新货」的断链。
 */
@Component
@RequiredArgsConstructor
public class ExchangeSendAfterSaleProcessor implements OrderAfterSaleProcessor {

    private final AfterSaleWriter writer;
    private final ExchangeAfterSaleFlow exchangeFlow;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        OrderAfterSaleService.AfterSaleDTO afterSale = writer.requireAllowed(context);
        Param param = context.params(Param.class);
        String exchangeOrderNo = afterSale.getExchangeOrderNo();
        exchangeFlow.activateExchangeOrder(exchangeOrderNo, context.getOperator());

        writer.advance(context, OrderAfterSale.builder()
                        .exchangeLogisticsCompany(param.getExchangeLogisticsCompany())
                        .exchangeLogisticsNo(param.getExchangeLogisticsNo())
                        .exchangeSendTime(LocalDateTime.now())
                        .build(),
                OrderAfterSale.Status.EXCHANGING, OrderLog.Action.EXCHANGE_SEND,
                "售后单[" + afterSale.getAfterSaleNo() + "]换货发货，换货单 " + exchangeOrderNo);
        OrderAfterSaleService.AfterSaleDTO completed = writer.advance(context,
                OrderAfterSale.builder().build(), OrderAfterSale.Status.COMPLETED,
                OrderLog.Action.AFTER_SALE_COMPLETE,
                "售后单[" + afterSale.getAfterSaleNo() + "]换货完成，换货单 " + exchangeOrderNo);
        return ProcessResult.success(completed, Map.of("exchangeOrderNo", exchangeOrderNo));
    }

    @Data
    public static class Param {
        /** 换货发出物流公司（人工补录；自动履约时由 TMS 承载） */
        private String exchangeLogisticsCompany;
        /** 换货发出物流单号 */
        private String exchangeLogisticsNo;
    }
}
