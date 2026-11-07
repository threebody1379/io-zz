package io.zz.ecs.order.processor.aftersale.common;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.entity.OrderAfterSaleItem;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.processor.aftersale.OrderAfterSaleProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * 申请 / 建单：会员发起逆向交易，生成待审核售后单。
 * <p>
 * 只做「建单语义」的参数解析与请求组装，状态机校验、明细汇总、单号 / 初始状态生成、
 * 落库与事件统一交给 {@link OrderAfterSaleService#upsert}，避免两条写入口径不一致。
 * <p>
 * <b>本动作只允许新建</b>：不带 id / status / 审核 / 物流 / 退款回写字段，杜绝历史上
 * {@code APPLY + status=APPROVED} 直改状态绕过动作层的旁路；状态推进一律走
 * {@code APPROVE / REJECT / WAITING_RETURN / ...} 等动作。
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
        Zssert.isNull(param.getId(), ResultCode.INVALID_PARAMS,
                "申请售后只用于建单，状态流转请使用 APPROVE / REJECT 等动作");
        // 取消订单售后单由订单取消动作自动生成（与订单 CANCELLED 终态同事务），不允许会员手工申请
        Zssert.check(param.getType() != OrderAfterSale.Type.CANCEL, ResultCode.INVALID_PARAMS,
                "取消订单售后单由订单取消动作生成，不能手工申请");

        // 落库 / 状态机 / 明细汇总 / 事件统一交给 upsert，本处理器只负责把动作参数转成领域请求
        OrderAfterSaleService.UpsertDTO upserted = afterSaleService.upsert(OrderAfterSaleService.UpsertReq.builder()
                .afterSale(OrderAfterSale.builder()
                        .afterSaleNo(param.getAfterSaleNo())
                        .orderId(param.getOrderId())
                        .orderNo(param.getOrderNo())
                        .memberId(param.getMemberId())
                        .merchantId(param.getMerchantId())
                        .storeId(param.getStoreId())
                        .type(param.getType())
                        .reasonType(param.getReasonType())
                        .reason(param.getReason())
                        .images(param.getImages())
                        .payNo(param.getPayNo())
                        .remark(param.getRemark())
                        .build())
                .items(param.getItems())
                .enableFeatures(param.getEnabledFeatures())
                .disableFeatures(param.getDisabledFeatures())
                .scene(context.getAction().getDesc())
                .logAction(OrderLog.Action.CREATE)
                .operator(context.getOperator())
                .build());

        return ProcessResult.success(upserted.getAfterSale());
    }

    /**
     * 申请参数：只描述「针对哪个订单、什么类型、明细与原因」。
     * <p>
     * 汇总字段（申请件数 / 退款金额）由明细汇总生成，审核 / 物流 / 退款回写字段只由后续动作写入，
     * 这里一律不接收。
     */
    @Data
    public static class Param {
        /** 建单时不允许传 id（保留字段用于识别并拒绝历史旁路调用） */
        Long id;
        String afterSaleNo;
        Long orderId;
        String orderNo;
        Long memberId;
        Long merchantId;
        Long storeId;
        OrderAfterSale.Type type;
        OrderAfterSale.ReasonType reasonType;
        String reason;
        List<String> images;
        String payNo;
        String remark;

        Set<OrderAfterSale.Feature> enabledFeatures;
        Set<OrderAfterSale.Feature> disabledFeatures;

        /** 售后明细：建单必填 */
        List<OrderAfterSaleItem> items;
    }
}
