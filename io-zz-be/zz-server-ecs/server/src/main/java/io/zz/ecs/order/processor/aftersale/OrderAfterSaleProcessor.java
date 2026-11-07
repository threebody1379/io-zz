package io.zz.ecs.order.processor.aftersale;

import io.zz.ecs.order.entity.OrderAfterSale;
import io.zz.ecs.order.processor.aftersale.common.ApplyAfterSaleProcessor;
import io.zz.ecs.order.processor.aftersale.common.ApproveAfterSaleProcessor;
import io.zz.ecs.order.processor.aftersale.common.CloseAfterSaleProcessor;
import io.zz.ecs.order.processor.aftersale.common.RefundAfterSaleProcessor;
import io.zz.ecs.order.processor.aftersale.common.RejectAfterSaleProcessor;
import io.zz.ecs.order.processor.aftersale.common.ReturnAfterSaleProcessor;
import io.zz.ecs.order.processor.aftersale.common.ReturnedAfterSaleProcessor;
import io.zz.ecs.order.processor.aftersale.common.WaitReturnAfterSaleProcessor;
import io.zz.ecs.order.processor.aftersale.exchange.ExchangeSendAfterSaleProcessor;
import io.zz.ecs.order.service.OrderAfterSaleService;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 售后单动作处理器：每个 Action 一个 {@code @Component}，由售后动作入口按 Action 分发。
 * <p>
 * 与订单 {@link io.zz.ecs.order.processor.order.OrderProcessor} 同一套范式，承载售后单的
 * 审核 / 寄回 / 退款 / 换货发货等「外部主动发起」的动作。
 * <p>
 * 动作按「申请 → 审核 → 寄回（按需）→ 退款 / 换货发货 → 完成」拆开，每个 Action 一个 {@code @Component}：
 * 跨类型通用的处理器在 {@code aftersale.common}，某类售后专属的处理器（换货发货）放在对应流程包，
 * 四类流程各自实现 {@code common.AfterSaleTypeFlow} 承载差异化规则。
 * 本接口只保留公共契约（Action / ProcessContext / ProcessResult），动作准入见 {@link Action#allowedFrom}。
 * 统一约定与订单动作保持一致：
 * <ul>
 *     <li>入口负责校验请求、加载售后单与操作人，处理器只关心自己的动作；</li>
 *     <li>所有处理器共用 {@link ProcessContext}，整体运行在同一事务内；</li>
 *     <li>动作参数由处理器自己声明并解析（{@link ProcessContext#params(Class)}），新增参数不需要改公共请求模型；</li>
 *     <li>售后单写入一律走 {@code OrderAfterSaleService} 的动作方法，状态机与汇总口径只在该处维护。</li>
 * </ul>
 */
public interface OrderAfterSaleProcessor {

    ProcessResult process(ProcessContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessContext {
        /** 动作 */
        private Action action;
        /** 入口预加载的售后单 */
        private OrderAfterSaleService.AfterSaleDTO afterSale;
        /** 动作参数：请求体原样传入，处理器按需解析自己关心的字段 */
        private Map<String, Object> params;
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(action, "处理动作不能为空");
            Zssert.checkNonNull(operator, "操作人不能为空");
        }

        /** 取入口预加载的售后单 */
        public OrderAfterSaleService.AfterSaleDTO requireAfterSale() {
            Zssert.checkNonNull(afterSale, "售后单不能为空");
            return afterSale;
        }

        /** 解析本动作参数：只声明自己需要的字段，多余字段（action / id 等）自动忽略。 */
        public <T> T params(Class<T> type) {
            return JsonUtil.convert(Optional.ofNullable(params).orElse(Map.of()), type);
        }
    }

    /**
     * 售后动作枚举：申请 → 审核 → 寄回（退货退款 / 换货）→ 退款 / 换货发货 → 完成。
     * <p>
     * 约定同订单动作：{@code desc} 为动作描述，{@code processor} 指向该动作的处理器，
     * {@code loadAfterSale} 表示入口是否按 id / afterSaleNo 预加载售后单。
     * {@link #allowedFrom} 按售后类型声明该动作允许的前置状态，空集合表示该类型不支持此动作，
     * 状态机本身仍由 {@link OrderAfterSale.Status#getPrev()} 在落库时做 CAS 兜底。
     */
    @Getter
    @AllArgsConstructor
    enum Action {
        /** 申请 / 建单：会员发起逆向交易，生成待审核售后单（只允许新建，不接受改单 / 直改状态） */
        APPLY("申请售后", ApplyAfterSaleProcessor.class, false),
        /** 审核通过：取消订单且无退款时自动完成，换货同时生成免支付换货单 */
        APPROVE("审核通过", ApproveAfterSaleProcessor.class, true),
        /** 审核拒绝：终态，记录审核人与拒绝原因 */
        REJECT("审核拒绝", RejectAfterSaleProcessor.class, true),
        /** 要求买家寄回商品：仅退货退款 / 换货 */
        WAITING_RETURN("要求寄回", WaitReturnAfterSaleProcessor.class, true),
        /** 买家登记寄回物流：状态不变，只回写退回物流与寄回时间 */
        RETURN("登记寄回物流", ReturnAfterSaleProcessor.class, true),
        /** 仓库确认收到退货：进入已寄回，之后才能退款 / 换货发货 */
        RETURNED("确认收到退货", ReturnedAfterSaleProcessor.class, true),
        /** 发起退款：向支付中心逐笔发起，退款成功由事件回写完成 */
        REFUND("发起退款", RefundAfterSaleProcessor.class, true),
        /** 换货发货：确认免支付换货单发货并完成售后单 */
        EXCHANGE_SEND("换货发货", ExchangeSendAfterSaleProcessor.class, true),
        /** 撤销 / 关闭售后：取消订单售后单由订单取消动作闭环，不允许单独撤销 */
        CLOSE("撤销售后", CloseAfterSaleProcessor.class, true),
        ;

        private final String desc;
        private final Class<? extends OrderAfterSaleProcessor> processor;
        private final boolean loadAfterSale;

        /** 该动作在指定售后类型下允许的前置状态；空集合表示类型不支持该动作 */
        public Set<OrderAfterSale.Status> allowedFrom(OrderAfterSale.Type type) {
            if (type == null) {
                return Set.of();
            }
            return switch (this) {
                case APPLY -> Set.of();
                case APPROVE, REJECT -> Set.of(OrderAfterSale.Status.APPLYING);
                case WAITING_RETURN -> isReturnRequired(type)
                        ? Set.of(OrderAfterSale.Status.APPROVED) : Set.of();
                case RETURN, RETURNED -> isReturnRequired(type)
                        ? Set.of(OrderAfterSale.Status.WAITING_RETURN) : Set.of();
                case REFUND -> switch (type) {
                    // 仅退款 / 已付款取消审核通过即退款；退货退款必须确认收到退货后才退款
                    case CANCEL, REFUND -> Set.of(OrderAfterSale.Status.APPROVED);
                    case RETURN_REFUND -> Set.of(OrderAfterSale.Status.RETURNED);
                    case EXCHANGE -> Set.of();
                };
                case EXCHANGE_SEND -> type == OrderAfterSale.Type.EXCHANGE
                        ? Set.of(OrderAfterSale.Status.RETURNED) : Set.of();
                case CLOSE -> type == OrderAfterSale.Type.CANCEL ? Set.of()
                        : Set.of(OrderAfterSale.Status.APPLYING, OrderAfterSale.Status.APPROVED,
                        OrderAfterSale.Status.WAITING_RETURN, OrderAfterSale.Status.RETURNED);
            };
        }

        private static boolean isReturnRequired(OrderAfterSale.Type type) {
            return type == OrderAfterSale.Type.RETURN_REFUND || type == OrderAfterSale.Type.EXCHANGE;
        }
    }

    /**
     * 动作统一返回：成功标识 + 提示 + 动作后的售后单 + 各动作自己的额外数据。
     */
    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class ProcessResult {
        private final Boolean success;
        private final String msg;
        /** 动作执行后的售后单 */
        private final OrderAfterSaleService.AfterSaleDTO afterSale;
        /** 各动作额外返回的数据，key 由动作自行约定 */
        private final Map<String, Object> data;

        public static ProcessResult success(OrderAfterSaleService.AfterSaleDTO afterSale) {
            return success(afterSale, null);
        }

        public static ProcessResult success(OrderAfterSaleService.AfterSaleDTO afterSale, Map<String, Object> data) {
            return ProcessResult.builder()
                    .success(true)
                    .afterSale(afterSale)
                    .data(data)
                    .build();
        }

        public static ProcessResult fail(String msg) {
            return ProcessResult.builder()
                    .success(false)
                    .msg(msg)
                    .build();
        }
    }
}
