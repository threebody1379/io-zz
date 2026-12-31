package io.zz.ecs.order.processor.aftersale.common;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 仓库确认收到退货：WAITING_RETURN → RETURNED，仅退货退款 / 换货可用。
 * <p>
 * 允许在收货时补录退回物流（买家未自行回填的场景），并保证 {@code returnTime} 有值：
 * 它是退货退款发起退款时「货已退回」的准入凭据。
 */
@Component
@RequiredArgsConstructor
public class ReturnedAfterSaleProcessor implements OrderAfterSaleProcessor {

    private final AfterSaleWriter writer;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        OrderAfterSaleService.AfterSaleDTO afterSale = writer.requireAllowed(context);
        Param param = context.params(Param.class);
        OrderAfterSale patch = OrderAfterSale.builder()
                .returnTime(Optional.ofNullable(afterSale.getReturnTime()).orElse(LocalDateTime.now()))
                .build();
        if (StringUtils.isNotBlank(param.getReturnLogisticsCompany())) {
            patch.setReturnLogisticsCompany(param.getReturnLogisticsCompany());
        }
        if (StringUtils.isNotBlank(param.getReturnLogisticsNo())) {
            patch.setReturnLogisticsNo(param.getReturnLogisticsNo());
        }

        return ProcessResult.success(writer.advance(context, patch,
                OrderAfterSale.Status.RETURNED, OrderLog.Action.RETURN_RECEIVE,
                "售后单[" + afterSale.getAfterSaleNo() + "]确认收到退货"));
    }

    @Data
    public static class Param {
        /** 收货时补录：退回物流公司 */
        private String returnLogisticsCompany;
        /** 收货时补录：退回物流单号 */
        private String returnLogisticsNo;
    }
}
