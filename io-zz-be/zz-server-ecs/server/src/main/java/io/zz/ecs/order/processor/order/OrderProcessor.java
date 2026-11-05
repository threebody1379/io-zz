package io.zz.ecs.order.processor.order;

import io.zz.ecs.order.processor.order.impl.CancelOrderProcessor;
import io.zz.ecs.order.processor.order.impl.CreateOrderProcessor;
import io.zz.ecs.order.processor.order.impl.ExchangeOrderProcessor;
import io.zz.ecs.order.processor.order.impl.FulfillOrderProcessor;
import io.zz.ecs.order.processor.order.impl.OrderPrepayProcessor;
import io.zz.ecs.order.processor.order.impl.QueryOrderProcessor;
import io.zz.ecs.order.processor.order.impl.RefundOrderProcessor;
import io.zz.ecs.order.service.OrderService;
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

/**
 * 订单动作处理器：每个 Action 一个 @Component，由 {@link OrderService#process} 按 Action 分发。
 * <p>
 * 与支付中心 {@code io.zz.ecs.pay.processor.PayOrderProcessor} 同一套范式，只承载「外部主动发起」的动作
 * （下单 / 发起支付，后续的取消 / 关单 / 发货 / 退款回写按同一模式扩展）。
 * <p>
 * 统一约定：
 * <ul>
 *     <li>入口（process）负责校验请求、加载订单（{@link Action#isLoadOrder()} 为 false 的动作除外）与操作人，
 *         处理器只关心自己的动作；</li>
 *     <li>所有处理器共用 {@link ProcessContext}，整体运行在 process 的事务内；</li>
 *     <li>动作参数由处理器自己声明并解析（{@link ProcessContext#params(Class)}），
 *         新增参数不需要改公共请求模型；</li>
 *     <li>订单写入一律走 {@code OrderService#upsert}，金额口径与状态推进规则只在该处维护。</li>
 * </ul>
 */
public interface OrderProcessor {

    ProcessResult process(ProcessContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessContext {
        /** 动作 */
        private Action action;
        /** 入口预加载的订单（下单时订单尚不存在，此处为空） */
        private OrderService.OrderDTO order;
        /** 动作参数：请求体原样传入，处理器按需解析自己关心的字段 */
        private Map<String, Object> params;
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(action, "处理动作不能为空");
            Zssert.checkNonNull(operator, "操作人不能为空");
        }

        /**
         * 取入口预加载的订单：下单（CREATE）时订单还不存在，不应调用本方法，故用显式方法兜底。
         */
        public OrderService.OrderDTO requireOrder() {
            Zssert.checkNonNull(order, "订单不能为空");
            return order;
        }

        /**
         * 解析本动作参数：只声明自己需要的字段，多余字段（action / id / orderNo 等）自动忽略。
         */
        public <T> T params(Class<T> type) {
            return JsonUtil.convert(Optional.ofNullable(params).orElse(Map.of()), type);
        }
    }

    @Getter
    @AllArgsConstructor
    enum Action {
        /** 下单：会员选购商品生成待支付订单 */
        CREATE("下单", CreateOrderProcessor.class, false),
        /** 发起支付：按订单待付金额（或本次金额）建支付单并向渠道下单（现金渠道即收款） */
        PAY("发起支付", OrderPrepayProcessor.class, true),
        /** 取消订单：仅未付齐的订单可取消，同时关闭未支付的支付单 */
        CANCEL("取消订单", CancelOrderProcessor.class, true),
        /** 主动查单：同步支付中心状态并补回写，解决回调丢失 / 事件延迟 */
        QUERY("主动查单", QueryOrderProcessor.class, true),
        /** 发起退款：对订单已收款发起支付侧退款，订单置 REFUNDING，退款成功由事件回写 */
        REFUND("发起退款", RefundOrderProcessor.class, true),
        /** 换货：由原订单生成一张换货单（新订单），换货后续流转另行处理 */
        EXCHANGE("换货", ExchangeOrderProcessor.class, true),
        /** 明细履约：按 itemIds 批量推进各行履约状态（支持同单部分履约），并聚合回写订单状态 */
        FULFILL("明细履约", FulfillOrderProcessor.class, true),
        ;

        private final String desc;
        private final Class<? extends OrderProcessor> processor;
        /** 入口是否按 id / orderNo 预加载订单：下单时尚无订单 */
        private final boolean loadOrder;
    }

    /**
     * 动作统一返回：成功标识 + 提示 + 动作后的订单 + 各动作自己的额外数据。
     * <p>
     * 差异化返回值统一放 {@link #data}（如 PAY 的 payNo / payParams / codeUrl），新增动作不需要改返回模型。
     */
    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class ProcessResult {
        private final Boolean success;
        private final String msg;
        /** 动作执行后的订单 */
        private final OrderService.OrderDTO order;
        /** 各动作额外返回的数据，key 由动作自行约定 */
        private final Map<String, Object> data;

        public static ProcessResult success(OrderService.OrderDTO order) {
            return success(order, null);
        }

        public static ProcessResult success(OrderService.OrderDTO order, Map<String, Object> data) {
            return ProcessResult.builder()
                    .success(true)
                    .order(order)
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
