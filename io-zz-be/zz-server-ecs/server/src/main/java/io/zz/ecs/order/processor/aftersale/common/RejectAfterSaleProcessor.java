package io.zz.ecs.order.processor.aftersale.common;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** 审核拒绝：APPLYING → REJECTED（终态），必须填写拒绝原因并回写审核人。 */
@Component
@RequiredArgsConstructor
public class RejectAfterSaleProcessor implements OrderAfterSaleProcessor {

    private final AfterSaleWriter writer;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        OrderAfterSaleService.AfterSaleDTO afterSale = writer.requireAllowed(context);
        Param param = context.params(Param.class);
        Zssert.checkStringNotEmpty(param.getReason(), "审核拒绝必须填写拒绝原因");
        WebOperator operator = context.getOperator();

        return ProcessResult.success(writer.advance(context, OrderAfterSale.builder()
                        .auditTime(LocalDateTime.now())
                        .auditorId(operator.getOperatorId())
                        .auditor(operator.getOperatorName())
                        .auditRemark(param.getReason())
                        .build(),
                OrderAfterSale.Status.REJECTED, OrderLog.Action.REJECT,
                "售后单[" + afterSale.getAfterSaleNo() + "]审核拒绝：" + param.getReason()));
    }

    @Data
    public static class Param {
        /** 拒绝原因（必填） */
        private String reason;
    }
}
