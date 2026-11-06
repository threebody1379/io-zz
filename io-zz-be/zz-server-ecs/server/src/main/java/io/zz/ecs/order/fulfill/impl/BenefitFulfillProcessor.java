package io.zz.ecs.order.fulfill.impl;

import io.zz.ecs.goods.entity.Sku;
import io.zz.ecs.member.benefit.entity.MemberBenefit;
import io.zz.ecs.member.benefit.entity.MemberBenefitRule;
import io.zz.ecs.member.benefit.processor.ShipProcessor;
import io.zz.ecs.member.benefit.service.MemberBenefitRuleService;
import io.zz.ecs.member.benefit.service.MemberBenefitService;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.fulfill.FulfillProcessor;
import io.zz.ecs.order.service.OrderItemService;
import io.zz.ecs.order.service.OrderService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 权益凭证履约路径：虚拟权益、门店自提 / 到店核销统一发放可核销权益凭证。
 * <p>
 * 发起：一批明细共用同一 {@code deliverCode}（权益规则）与 {@code bizNo}（订单号），
 * 规则只解析一次；每个明细按自身数量发 N 份独立权益，逐行回填各自的权益编码数组。
 * {@code sourceNo} 为 {@code ORDER_ITEM:<bizNo>:<orderItemNo>:<index>}，既是发放幂等键，
 * 也是权益消息反查本行的依据。
 * <p>
 * 规则来源：虚拟商品（{@code VIRTUAL}）用 SKU 快照的 {@code deliver_code} 查权益规则；
 * 自提 / 核销行（{@code PICKUP / VERIFY}）没有 SKU 权益规则，按
 * {@link MemberBenefitRule.Type#OFFLINE_SERVICE} 取一条启用的线下服务次数规则。
 * 核销码即 {@code member_benefit.code}，到店核销走权益域的核销入口，不回写订单。
 * <p>
 * 发放完成即履约完成：{@link FulfillResult#getTargetStatus()} 返回 {@code COMPLETED}，
 * 由 {@code FulfillExecutor} 在回填单号的同一事务内 CAS 推进并聚合订单主状态。
 * 下方 {@link #callback} 保留用于兼容在途的权益发放消息，重复到达时由状态机幂等跳过。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BenefitFulfillProcessor implements FulfillProcessor {

    /** 权益来源单号前缀：{@code ORDER_ITEM:<bizNo>:<orderItemNo>:<index>}（index 从 1 起按份独立发放） */
    private static final String BENEFIT_SOURCE_PREFIX = "ORDER_ITEM:";

    /** 判断权益发放消息是否来自订单履约：人工 / 活动发放不回写订单 */
    public static boolean isOrderFulfillSource(String sourceNo) {
        return StringUtils.isNotBlank(sourceNo) && sourceNo.startsWith(BENEFIT_SOURCE_PREFIX);
    }

    /** 生成权益发放的幂等来源单号：同一行第 N 份在重试时仍拿到同一单号 */
    private static String benefitSourceNo(String bizNo, String orderItemNo, int index) {
        return BENEFIT_SOURCE_PREFIX + bizNo + ":" + orderItemNo + ":" + index;
    }

    private final MemberBenefitService memberBenefitService;
    private final MemberBenefitRuleService memberBenefitRuleService;
    private final OrderItemService orderItemService;

    @Override
    public FulfillProcessor.FulfillPath path() {
        return FulfillProcessor.FulfillPath.BENEFIT;
    }

    @Override
    public List<FulfillResult> fulfill(FulfillContext context) {
        OrderService.OrderDTO order = context.getOrder();
        String bizNo = context.getBizNo();
        MemberBenefitRule rule = resolveRule(context);
        Zssert.check(order.getMemberId() != null && order.getMemberId() > 0,
                ResultCode.INVALID_PARAMS, "订单[{}]未绑定会员，无法发放权益", bizNo);

        List<FulfillResult> results = new ArrayList<>(context.getItems().size());
        for (OrderItem item : context.getItems()) {
            int quantity = Optional.ofNullable(item.getQuantity()).filter(e -> e > 0).orElse(1);
            List<String> codes = new ArrayList<>(quantity);
            for (int i = 1; i <= quantity; i++) {
                ShipProcessor.ShipResult result = memberBenefitService.ship(MemberBenefitService.ShipReq.builder()
                        .memberId(order.getMemberId())
                        .ruleId(rule.getId())
                        .source(MemberBenefit.Source.AUTO)
                        .sourceNo(benefitSourceNo(bizNo, item.getOrderItemNo(), i))
                        .summary("订单[" + bizNo + "]履约发放")
                        .remark("订单明细[" + item.getOrderItemNo() + "]第" + i + "/" + quantity + "份")
                        .operator(WebOperator.SYS)
                        .build());
                Zssert.check(result != null && Boolean.TRUE.equals(result.getSuccess())
                                && result.getBenefit() != null && StringUtils.isNotBlank(result.getBenefit().getCode()),
                        ResultCode.INVALID_PARAMS, "订单明细[{}]权益发放失败：{}",
                        item.getId(), result == null ? "无发放结果" : result.getMsg());
                codes.add(result.getBenefit().getCode());
            }
            results.add(FulfillResult.builder()
                    .orderItemId(item.getId())
                    .fulfillNos(codes)
                    // 交付物已发放完成，行履约到此为止；后续到店核销属于权益自身生命周期
                    .targetStatus(OrderItem.FulfillStatus.COMPLETED)
                    .build());
        }
        return results;
    }

    /**
     * 解析本批次使用的权益规则：虚拟商品按 SKU 快照的权益规则编码；
     * 自提 / 核销行没有该编码，按线下服务次数类型取一条启用规则（由 member.sql 初始化默认规则）。
     */
    private MemberBenefitRule resolveRule(FulfillContext context) {
        String ruleCode = context.deliverCode();
        if (StringUtils.isNotBlank(ruleCode)) {
            return memberBenefitRuleService.list(MemberBenefitRuleService.ListReq.builder()
                            .code(ruleCode)
                            .status(EnableEnum.ENABLE)
                            .limitSize(1)
                            .build())
                    .stream().findFirst()
                    .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException(
                            "权益规则[{}]不存在或已禁用", ruleCode));
        }
        boolean voucherBatch = context.getItems().stream().allMatch(e ->
                e.getDeliveryType() == Sku.DeliveryType.PICKUP
                        || e.getDeliveryType() == Sku.DeliveryType.VERIFY);
        Zssert.check(voucherBatch, ResultCode.INVALID_PARAMS,
                "权益履约批次[{}]未维护权益规则编码", context.getBizNo());
        return memberBenefitRuleService.list(MemberBenefitRuleService.ListReq.builder()
                        .type(MemberBenefitRule.Type.OFFLINE_SERVICE)
                        .status(EnableEnum.ENABLE)
                        .orderByAsc(List.of(MemberBenefitRule::getId))
                        .limitSize(1)
                        .build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException(
                        "未配置启用的线下服务次数权益规则[{}]", MemberBenefitRule.Type.OFFLINE_SERVICE.name()));
    }

    /** 权益发放回调：兼容在途消息，解析来源单号、定位明细、校验归属与全部份数到账后返回待推进结果 */
    @Override
    public List<FulfillCallbackResult> callback(FulfillCallbackContext context) {
        String sourceNo = context.getSourceNo();
        String benefitCode = context.getBenefitCode();
        if (!isOrderFulfillSource(sourceNo) || StringUtils.isBlank(benefitCode)) {
            return List.of();
        }
        String[] parts = sourceNo.split(":");
        if (parts.length != 4) {
            log.warn("权益来源单号格式非法，跳过: {}", sourceNo);
            return List.of();
        }
        // 兼容在途消息：第 2 段是纯数字说明是早期「内嵌 orderId」格式，新版为业务单号（订单号）
        boolean legacyOrder = StringUtils.isNumeric(parts[1]);
        Long orderId = null;
        if (legacyOrder) {
            try {
                orderId = Long.valueOf(parts[1]);
            } catch (NumberFormatException e) {
                log.warn("权益来源单号格式非法，跳过: {}", sourceNo);
                return List.of();
            }
        }
        String bizNo = legacyOrder ? null : parts[1];
        String itemRef = parts[2];
        // 兼容更早期「内嵌自增明细ID」格式：纯数字按 id 反查，否则按明细业务单号反查
        OrderItemService.OrderItemDTO item = StringUtils.isNumeric(itemRef)
                ? itemOf(Long.valueOf(itemRef))
                : itemByNo(itemRef);
        boolean owned = item != null && (legacyOrder
                ? orderId.equals(item.getOrderId())
                : bizNo.equals(item.getOrderNo()));
        if (!owned) {
            log.warn("权益来源单号与明细归属不匹配，跳过: sourceNo={}", sourceNo);
            return List.of();
        }
        List<String> codes = OrderItem.fulfillNos(item.getFulfillNo());
        int quantity = Optional.ofNullable(item.getQuantity()).filter(e -> e > 0).orElse(1);
        // 全部份数都发放完成才置已履约，避免 quantity>1 时第 1 份到账就提前结束这一行
        if (!codes.contains(benefitCode) || codes.size() < quantity) {
            log.info("权益未全部到账，暂不推进: itemId={}, benefitCode={}, {}/{}",
                    item.getId(), benefitCode, codes.size(), quantity);
            return List.of();
        }
        return List.of(FulfillCallbackResult.builder()
                .item(item)
                .targetStatus(OrderItem.FulfillStatus.COMPLETED)
                .messageNo(benefitCode)
                .remark("权益发放完成：" + benefitCode)
                .build());
    }

    /** 按明细业务单号反查履约行 */
    private OrderItemService.OrderItemDTO itemByNo(String orderItemNo) {
        return orderItemService.list(OrderItemService.ListReq.builder()
                        .orderItemNo(orderItemNo)
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
    }

    /** 兼容旧版在途消息：按自增明细ID反查履约行 */
    private OrderItemService.OrderItemDTO itemOf(Long itemId) {
        return orderItemService.list(OrderItemService.ListReq.builder()
                        .id(itemId)
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
    }
}
