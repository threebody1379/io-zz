package io.zz.ecs.order.processor.aftersale;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderAfterSaleItem;
import io.zz.ecs.order.service.OrderAfterSaleService;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 申请 / 建单：会员发起逆向交易，生成待审核售后单。
 * <p>
 * 只做「建单语义」的参数解析与请求组装，状态机校验、明细汇总、单号 / 初始状态生成、
 * 落库与事件统一交给 {@link OrderAfterSaleService#upsert}，避免两条写入口径不一致。
 * <p>
 * 与订单 CREATE 同范式：动作参数由本处理器自己声明（{@link Param}），新增字段不需要改公共请求模型。
 */
@Slf4j
@Component("afterSaleApplyProcessor")
public class ApplyAfterSaleProcessor implements OrderAfterSaleProcessor {

    private final OrderAfterSaleService afterSaleService;

    public ApplyAfterSaleProcessor(OrderAfterSaleService afterSaleService) {
        this.afterSaleService = afterSaleService;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);

        // 落库 / 状态机 / 明细汇总 / 事件统一交给 upsert，本处理器只负责把动作参数转成领域请求
        OrderAfterSaleService.UpsertDTO upserted = afterSaleService.upsert(OrderAfterSaleService.UpsertReq.builder()
                .afterSale(OrderAfterSale.builder()
                        .id(param.getId())
                        .afterSaleNo(param.getAfterSaleNo())
                        .orderId(param.getOrderId())
                        .orderNo(param.getOrderNo())
                        .memberId(param.getMemberId())
                        .merchantId(param.getMerchantId())
                        .storeId(param.getStoreId())
                        .type(param.getType())
                        .status(param.getStatus())
                        .reasonType(param.getReasonType())
                        .reason(param.getReason())
                        .images(param.getImages())
                        .applyQuantity(param.getApplyQuantity())
                        .refundAmount(param.getRefundAmount())
                        .payNo(param.getPayNo())
                        .returnLogisticsCompany(param.getReturnLogisticsCompany())
                        .returnLogisticsNo(param.getReturnLogisticsNo())
                        .returnTime(param.getReturnTime())
                        .exchangeLogisticsCompany(param.getExchangeLogisticsCompany())
                        .exchangeLogisticsNo(param.getExchangeLogisticsNo())
                        .exchangeSendTime(param.getExchangeSendTime())
                        .exchangeOrderNo(param.getExchangeOrderNo())
                        .auditRemark(param.getAuditRemark())
                        .cancelReason(param.getCancelReason())
                        .remark(param.getRemark())
                        .build())
                .items(param.getItems())
                .enableFeatures(param.getEnabledFeatures())
                .disableFeatures(param.getDisabledFeatures())
                .scene(context.getAction().getDesc())
                .operator(context.getOperator())
                .build());

        return ProcessResult.success(upserted.getAfterSale());
    }

    /**
     * 申请参数：字段命名对前端友好，只描述「针对哪个订单、什么类型、明细与原因」，不接收汇总 / 回写字段。
     */
    @Data
    public static class Param {
        Long id;
        String afterSaleNo;
        Long orderId;
        String orderNo;
        Long memberId;
        Long merchantId;
        Long storeId;
        OrderAfterSale.Type type;
        OrderAfterSale.Status status;
        OrderAfterSale.ReasonType reasonType;
        String reason;
        List<String> images;
        Integer applyQuantity;
        BigDecimal refundAmount;
        String payNo;

        String returnLogisticsCompany;
        String returnLogisticsNo;
        LocalDateTime returnTime;
        String exchangeLogisticsCompany;
        String exchangeLogisticsNo;
        LocalDateTime exchangeSendTime;
        String exchangeOrderNo;

        String auditRemark;
        String cancelReason;
        String remark;

        Set<OrderAfterSale.Feature> enabledFeatures;
        Set<OrderAfterSale.Feature> disabledFeatures;

        /** 售后明细：建单必填；null 表示不修改 */
        List<OrderAfterSaleItem> items;
    }
}
