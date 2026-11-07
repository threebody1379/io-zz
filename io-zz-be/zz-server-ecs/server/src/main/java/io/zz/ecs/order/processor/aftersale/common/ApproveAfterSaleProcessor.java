package io.zz.ecs.order.processor.aftersale.common;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 审核通过（通用动作）：APPLYING → APPROVED，回写审核人 / 审核时间 / 备注。
 * <p>
 * 类型差异不在本类里分支，统一交给 {@link AfterSaleTypeFlows} 找到的流程：
 * 取消流程负责未付款自动完成；换货流程只对未带 {@code exchangeOrderNo} 的历史 / 手工申请补建免支付换货单
 * （订单动作 {@code EXCHANGE} 已在申请时预生成）。
 */
@Component
@RequiredArgsConstructor
public class ApproveAfterSaleProcessor implements OrderAfterSaleProcessor {

    private final AfterSaleWriter writer;
    private final AfterSaleTypeFlows flows;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        OrderAfterSaleService.AfterSaleDTO afterSale = writer.requireAllowed(context);
        Param param = context.params(Param.class);
        AfterSaleTypeFlow flow = flows.of(afterSale.getType());

        OrderAfterSale patch = flow.approvePatch(context, afterSale);
        patch.setAuditRemark(param.getAuditRemark());
        OrderAfterSaleService.AfterSaleDTO approved = writer.advance(context, patch,
                OrderAfterSale.Status.APPROVED, OrderLog.Action.APPROVE,
                "售后单[" + afterSale.getAfterSaleNo() + "]审核通过，类型 " + afterSale.getType());
        return ProcessResult.success(flow.afterApproved(context, approved, writer));
    }

    @Data
    public static class Param {
        /** 审核备注 / 处理说明 */
        private String auditRemark;
    }
}
