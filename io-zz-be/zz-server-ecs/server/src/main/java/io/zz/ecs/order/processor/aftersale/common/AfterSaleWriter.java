package io.zz.ecs.order.processor.aftersale.common;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 售后动作的统一写入口：动作准入校验、状态推进、业务字段回写、日志与事件都收敛到这里。
 * <p>
 * 处理器只声明「本次动作要回写哪些字段 + 推进到哪个状态」，实际落库仍走
 * {@link OrderAfterSaleService#upsert}（状态机 CAS、汇总口径、事件与日志都在那里维护），
 * 避免每个动作各自拼 update 造成口径分叉。
 */
@Component
@RequiredArgsConstructor
public class AfterSaleWriter {

    private final OrderAfterSaleService afterSaleService;

    /**
     * 动作准入：售后类型支持该动作（{@link OrderAfterSaleProcessor.Action#allowedFrom}），
     * 且当前状态在该动作允许的前置状态集合内。
     */
    public OrderAfterSaleService.AfterSaleDTO requireAllowed(OrderAfterSaleProcessor.ProcessContext context) {
        OrderAfterSaleService.AfterSaleDTO afterSale = context.requireAfterSale();
        OrderAfterSaleProcessor.Action action = context.getAction();
        Set<OrderAfterSale.Status> allowed = action.allowedFrom(afterSale.getType());
        Zssert.check(!allowed.isEmpty(), ResultCode.INVALID_PARAMS,
                "售后类型[{}]不支持动作[{}]", afterSale.getType(), action.getDesc());
        Zssert.check(afterSale.getStatus() != null && allowed.contains(afterSale.getStatus()),
                ResultCode.INVALID_PARAMS, "售后单[{}]状态[{}]不能执行[{}]",
                afterSale.getAfterSaleNo(), afterSale.getStatus(), action.getDesc());
        return afterSale;
    }

    /**
     * 推进状态：{@code patch} 只放本次动作需要回写的业务字段（审核人、退回物流、换货单号等），
     * id / 状态 / 终态时间由本方法补齐。
     */
    public OrderAfterSaleService.AfterSaleDTO advance(OrderAfterSaleProcessor.ProcessContext context,
                                                      OrderAfterSale patch, OrderAfterSale.Status toStatus,
                                                      OrderLog.Action logAction, String logContent) {
        Zssert.checkNonNull(toStatus, "推进后的售后状态不能为空");
        return write(context, patch, toStatus, logAction, logContent);
    }

    /** 只回写业务字段 / 留痕，不改变状态（如买家登记退回物流）。 */
    public OrderAfterSaleService.AfterSaleDTO update(OrderAfterSaleProcessor.ProcessContext context,
                                                     OrderAfterSale patch,
                                                     OrderLog.Action logAction, String logContent) {
        return write(context, patch, null, logAction, logContent);
    }

    private OrderAfterSaleService.AfterSaleDTO write(OrderAfterSaleProcessor.ProcessContext context,
                                                      OrderAfterSale patch, OrderAfterSale.Status toStatus,
                                                      OrderLog.Action logAction, String logContent) {
        Zssert.checkNonNull(patch, "售后单变更内容不能为空");
        patch.setId(context.requireAfterSale().getId());
        patch.setStatus(toStatus);
        // 终态时间统一在这里补齐，避免各处理器漏写
        if (toStatus == OrderAfterSale.Status.COMPLETED) {
            patch.setFinishTime(LocalDateTime.now());
        }
        if (toStatus == OrderAfterSale.Status.CLOSED) {
            patch.setCloseTime(LocalDateTime.now());
        }
        return afterSaleService.upsert(OrderAfterSaleService.UpsertReq.builder()
                .afterSale(patch)
                .scene(context.getAction().getDesc())
                .logAction(logAction)
                .logContent(logContent)
                .operator(context.getOperator())
                .build()).getAfterSale();
    }
}
