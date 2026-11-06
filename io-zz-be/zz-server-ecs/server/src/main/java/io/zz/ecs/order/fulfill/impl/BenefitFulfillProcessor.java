package io.zz.ecs.order.fulfill.impl;

import io.zz.ecs.member.benefit.entity.MemberBenefit;
import io.zz.ecs.member.benefit.processor.ShipProcessor;
import io.zz.ecs.member.benefit.service.MemberBenefitRuleService;
import io.zz.ecs.member.benefit.service.MemberBenefitService;
import io.zz.ecs.order.entity.OrderItem;
import io.zz.ecs.order.fulfill.FulfillProcessor;
import io.zz.ecs.order.service.OrderItemService;
import io.zz.ecs.order.service.OrderService;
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
 * 权益履约路径：发起侧按批次发权益，回调侧解析权益发放消息并判断本行是否全部到账。
 * <p>
 * 发起：一批明细共用同一 {@code deliverCode}（权益规则）与 {@code bizNo}（订单号），
 * 规则只解析一次；每个明细仍按自身数量发 N 份独立权益，逐行回填各自的权益编码数组。
 * {@code sourceNo} 为 {@code ORDER_ITEM:<bizNo>:<orderItemNo>:<index>}，既是发放幂等键，
 * 也是权益消息反查本行的依据；前缀、生成与判定规则都封装在本实现
 * （{@link #benefitSourceNo(String, String, int)}、{@link #isOrderFulfillSource(String)}）。
 * <p>
 * 回调：按 {@code sourceNo} 定位明细，只有本行份数全部到账才返回「推进到已履约」的结果，
 * 交由 {@code FulfillCallbackExecutor} 统一 CAS 更新与刷新订单。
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
        String ruleCode = context.deliverCode();
        Zssert.checkStringNotEmpty(ruleCode, ResultCode.INVALID_PARAMS,
                "权益履约批次[{}]未维护权益规则编码", bizNo);
        MemberBenefitRuleService.MemberBenefitRuleDTO rule = memberBenefitRuleService.list(
                        MemberBenefitRuleService.ListReq.builder()
                                .code(ruleCode)
                                .limitSize(1)
                                .build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException(
                        "权益规则[{}]不存在", ruleCode));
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
                    .build());
        }
        return results;
    }

    /** 权益发放回调：解析来源单号、定位明细、校验归属与全部份数到账后，返回待推进到已履约的结果 */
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
