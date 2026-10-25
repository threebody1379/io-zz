package io.zz.ecs.pay.processor.impl.pay;

import io.zz.ecs.pay.entity.PayRefund;
import io.zz.ecs.pay.processor.PayOrderProcessor;
import io.zz.ecs.pay.service.PayOrderQueryService.PayOrderDTO;
import io.zz.ecs.pay.service.PayRefundQueryService.PayRefundDTO;
import io.zz.ecs.pay.service.PayRefundService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 发起退款：在已收款的支付单上建退款单（INIT），只落单不调渠道。
 * <p>
 * 出款由退款单新建事件驱动 {@link RefundExecuteProcessor} 自动执行（{@code PayRefundExecuteHandler}），
 * 调用方无需再手工调用执行接口；退款单只能由支付单派生，金额、渠道、商户与组织信息全部按支付单快照回填，
 * 可退额度校验（含在途退款占用）在出款时加支付单行锁完成，建单阶段不加锁。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RefundApplyProcessor implements PayOrderProcessor {
    private final PayRefundService payRefundService;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        PayOrderDTO order = context.requireOrder();
        Param param = context.params(Param.class);
        Zssert.checkNonNull(param.getRefundAmount(), ResultCode.INVALID_PARAMS, "退款金额不能为空");
        Zssert.isTrue(param.getRefundAmount().signum() > 0, "退款金额必须大于0");
        // 只有已收款的支付单才能派生退款单
        Zssert.check(order.getStatus().isPaid(), ResultCode.INVALID_PARAMS,
                "支付订单[%s]当前状态[%s]不可退款", order.getPayNo(), order.getStatus().getDesc());

        PayRefundDTO refund = payRefundService.upsert(PayRefundService.UpsertReq.builder()
                .refund(PayRefund.builder()
                        .payOrderId(order.getId())
                        .refundAmount(param.getRefundAmount())
                        .reason(param.getReason())
                        .callbackUrl(param.getCallbackUrl())
                        .bizNo(param.getBizNo())
                        .remark(param.getRemark())
                        .build())
                .scene("支付单发起退款")
                .operator(context.getOperator())
                .build()).getRefund();

        log.info("支付单发起退款: payNo={}, refundNo={}, amount={}, status={}",
                order.getPayNo(), refund.getRefundNo(), refund.getRefundAmount(), refund.getStatus());
        return ProcessResult.success(order, Map.of("refund", refund));
    }

    /**
     * 本动作参数（REFUND）：退款单由支付单按此创建，不允许外部单独建单。
     */
    @Data
    public static class Param {
        /** 退款金额（必填，不得超过支付单剩余可退金额） */
        private BigDecimal refundAmount;
        /** 退款原因 */
        private String reason;
        /** 渠道退款通知地址（为空时使用渠道配置里的 callbackUrl） */
        private String callbackUrl;
        /** 业务单号（为空时沿用支付单的 bizNo） */
        private String bizNo;
        /** 备注 */
        private String remark;
    }
}
