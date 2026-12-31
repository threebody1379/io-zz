package io.zz.ecs.order.processor.aftersale.common;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.support.common.exception.Zssert;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 买家登记寄回物流：状态保持 WAITING_RETURN，只回写退回物流公司 / 单号 / 寄回时间。
 * <p>
 * 与「确认收到退货」分开：买家回填物流不等于仓库已收货，收货后才允许退款 / 换货发货。
 */
@Component
@RequiredArgsConstructor
public class ReturnAfterSaleProcessor implements OrderAfterSaleProcessor {

    private final AfterSaleWriter writer;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        OrderAfterSaleService.AfterSaleDTO afterSale = writer.requireAllowed(context);
        Param param = context.params(Param.class);
        Zssert.checkStringNotEmpty(param.getReturnLogisticsCompany(), "退回物流公司不能为空");
        Zssert.checkStringNotEmpty(param.getReturnLogisticsNo(), "退回物流单号不能为空");

        OrderAfterSaleService.AfterSaleDTO updated = writer.update(context, OrderAfterSale.builder()
                        .returnLogisticsCompany(param.getReturnLogisticsCompany())
                        .returnLogisticsNo(param.getReturnLogisticsNo())
                        .returnTime(Optional.ofNullable(param.getReturnTime()).orElse(LocalDateTime.now()))
                        .build(),
                OrderLog.Action.RETURN_SHIP,
                "售后单[" + afterSale.getAfterSaleNo() + "]买家寄回，物流 "
                        + param.getReturnLogisticsCompany() + " / " + param.getReturnLogisticsNo());
        return ProcessResult.success(updated);
    }

    @Data
    public static class Param {
        /** 退回物流公司（必填） */
        private String returnLogisticsCompany;
        /** 退回物流单号（必填） */
        private String returnLogisticsNo;
        /** 寄回时间（不传取当前时间） */
        private LocalDateTime returnTime;
    }
}
