package io.zz.ecs.order.processor.aftersale.common;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor.ProcessContext;
import io.zz.ecs.order.service.OrderAfterSaleService.AfterSaleDTO;
import io.zz.support.common.web.WebOperator;

import java.time.LocalDateTime;

/**
 * 售后类型流程：每类售后（取消 / 仅退款 / 退货退款 / 换货）一个实现，放在各自的流程包里。
 * <p>
 * 通用动作处理器（{@code common} 包）只负责编排状态机与公共字段，类型差异通过本接口的钩子下沉到流程包：
 * <ul>
 *     <li>{@link #approvePatch}：审核写入的字段补丁，换货流程借此追加换货单号；</li>
 *     <li>{@link #afterApproved}：审核通过后的后续动作，取消流程借此自动完成无退款售后单；</li>
 *     <li>{@link #checkRefund}：发起退款前的类型校验。</li>
 * </ul>
 * 新增售后类型只需加一个实现 + 类型枚举项 + 对应 Action 准入，不用改通用处理器。
 */
public interface AfterSaleTypeFlow {

    /** 本流程处理的售后类型 */
    OrderAfterSale.Type type();

    /** 审核写入的字段补丁：默认回写审核人 / 审核时间，类型流程可追加自己的字段。 */
    default OrderAfterSale approvePatch(ProcessContext context, AfterSaleDTO afterSale) {
        WebOperator operator = context.getOperator();
        return OrderAfterSale.builder()
                .auditTime(LocalDateTime.now())
                .auditorId(operator.getOperatorId())
                .auditor(operator.getOperatorName())
                .build();
    }

    /** 审核通过（状态已推进到 APPROVED）后的差异化处理；默认停在 APPROVED。 */
    default AfterSaleDTO afterApproved(ProcessContext context, AfterSaleDTO approved, AfterSaleWriter writer) {
        return approved;
    }

    /** 发起退款前的类型校验；默认无额外校验。 */
    default void checkRefund(AfterSaleDTO afterSale) {
    }
}
