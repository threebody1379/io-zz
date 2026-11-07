package io.zz.ecs.order.processor.aftersale.common;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 要求买家寄回：APPROVED → WAITING_RETURN，仅退货退款 / 换货可用。
 * 审核通过不代表货已寄回，必须经本动作进入待寄回，之后才能由 RETURNED 确认收货。
 */
@Component
@RequiredArgsConstructor
public class WaitReturnAfterSaleProcessor implements OrderAfterSaleProcessor {

    private final AfterSaleWriter writer;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        OrderAfterSaleService.AfterSaleDTO afterSale = writer.requireAllowed(context);
        Param param = context.params(Param.class);
        String remark = Optional.ofNullable(param.getRemark())
                .filter(StringUtils::isNotBlank)
                .orElse("审核通过，请寄回商品");

        return ProcessResult.success(writer.advance(context, OrderAfterSale.builder()
                        .remark(remark)
                        .build(),
                OrderAfterSale.Status.WAITING_RETURN, OrderLog.Action.UPDATE,
                "售后单[" + afterSale.getAfterSaleNo() + "]要求买家寄回商品"));
    }

    @Data
    public static class Param {
        /** 寄回说明（退回地址 / 注意事项） */
        private String remark;
    }
}
