package io.zz.ecs.order.processor.aftersale.common;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.support.common.exception.Zssert;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 撤销 / 关闭售后：非终态 → CLOSED，记录撤销原因与关闭时间。
 * <p>
 * 取消订单售后单由订单取消动作闭环（订单已置 CANCELLED），不允许单独撤销，
 * 准入见 {@link Action#allowedFrom}；已进入退款中 / 换货处理中的售后单也不允许撤销。
 */
@Component
@RequiredArgsConstructor
public class CloseAfterSaleProcessor implements OrderAfterSaleProcessor {

    private final AfterSaleWriter writer;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        OrderAfterSaleService.AfterSaleDTO afterSale = writer.requireAllowed(context);
        Param param = context.params(Param.class);
        Zssert.checkStringNotEmpty(param.getCancelReason(), "撤销售后必须填写撤销原因");

        return ProcessResult.success(writer.advance(context, OrderAfterSale.builder()
                        .cancelReason(param.getCancelReason())
                        .build(),
                OrderAfterSale.Status.CLOSED, OrderLog.Action.AFTER_SALE_CLOSE,
                "售后单[" + afterSale.getAfterSaleNo() + "]撤销：" + param.getCancelReason()));
    }

    @Data
    public static class Param {
        /** 撤销原因（必填） */
        private String cancelReason;
    }
}
