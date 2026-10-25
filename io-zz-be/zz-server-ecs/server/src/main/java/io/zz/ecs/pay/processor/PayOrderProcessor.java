package io.zz.ecs.pay.processor;

import io.zz.ecs.pay.processor.impl.pay.CloseOrderProcessor;
import io.zz.ecs.pay.processor.impl.pay.CreateOrderProcessor;
import io.zz.ecs.pay.processor.impl.pay.MicropayProcessor;
import io.zz.ecs.pay.processor.impl.pay.PrepayProcessor;
import io.zz.ecs.pay.processor.impl.pay.QueryOrderProcessor;
import io.zz.ecs.pay.processor.impl.pay.RefundApplyProcessor;
import io.zz.ecs.pay.processor.impl.pay.RefundExecuteProcessor;
import io.zz.ecs.pay.processor.impl.pay.ReverseOrderProcessor;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.ecs.pay.service.PayOrderService;
import io.zz.ecs.pay.service.PayRefundQueryService;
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
 * 支付单动作处理器：每个 Action 一个 @Component，由 {@link PayOrderService#process} 按 Action 分发。
 * <p>
 * 只承载「外部服务主动发起」的动作；渠道异步通知由渠道触发、
 * 退款后刷新支付单等纯内部状态收敛逻辑也不属于外部动作，
 * 分别走 {@link PayOrderService#callback} / {@link PayOrderService#refreshRefundInfo} 等独立方法。
 * <p>
 * 统一约定：
 * <ul>
 *     <li>入口（process）负责校验请求、加载支付单（{@link Action#isLoadOrder()} 为 false 的动作除外）与操作人，
 *         处理器只关心自己的动作；</li>
 *     <li>所有处理器共用 {@link ProcessContext}，整体运行在 process 的事务内；</li>
 *     <li>动作参数由处理器自己声明并解析（{@link ProcessContext#params(Class)}），
 *         入口不再为每个动作准备字段，新增参数不需要改公共请求模型；</li>
 *     <li>支付单写入（建单 / 状态流转 / 字段更新）一律走 {@code PayOrderService#upsert}，
 *         并发流转用 {@code PayOrder.Status#getPrev()} 等状态机属性做 CAS；
 *         支付单 / 渠道加载与渠道请求日志由基类 {@link AbstractPayOrderProcessor} 统一提供；</li>
 *     <li>渠道交互走 {@code PayChannelProcessor} 适配器，处理器不直接拼渠道报文。</li>
 * </ul>
 */
public interface PayOrderProcessor {

    ProcessResult process(ProcessContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessContext {
        /** 动作 */
        private Action action;
        /** 入口预加载的支付单（CREATE 建单时单据尚不存在、REFUND_EXECUTE 由退款单定位，此处为空） */
        private PayOrderQueryService.PayOrderDTO order;
        /** 动作参数：请求体原样传入，处理器按需解析自己关心的字段 */
        private Map<String, Object> params;
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(action, "处理动作不能为空");
            Zssert.checkNonNull(operator, "操作人不能为空");
        }

        /**
         * 取入口预加载的支付单。
         * <p>
         * 建单（CREATE）时尚无单据、执行退款（REFUND_EXECUTE）由退款单定位，入口都不预加载支付单，
         * 这两个动作不应调用本方法，故这里用显式方法兜底。
         */
        public PayOrderQueryService.PayOrderDTO requireOrder() {
            Zssert.checkNonNull(order, "支付订单不能为空");
            return order;
        }

        /**
         * 解析本动作参数：只声明自己需要的字段，多余字段（action / id / payNo 等）自动忽略。
         */
        public <T> T params(Class<T> type) {
            return JsonUtil.convert(Optional.ofNullable(params).orElse(Map.of()), type);
        }
    }

    @Getter
    @AllArgsConstructor
    enum Action {
        /** 建单：创建 INIT 支付单，支付单号由后端生成 */
        CREATE("建单", CreateOrderProcessor.class, false),
        PREPAY("发起支付", PrepayProcessor.class, true),
        MICROPAY("付款码支付", MicropayProcessor.class, true),
        QUERY("主动查单", QueryOrderProcessor.class, true),
        REVERSE("撤销", ReverseOrderProcessor.class, true),
        CLOSE("关单", CloseOrderProcessor.class, true),
        /** 发起退款：在支付单上建退款单（INIT），只落单不调渠道 */
        REFUND("发起退款", RefundApplyProcessor.class, true),
        /** 执行退款：对已发起的退款单调渠道出款并回写已退金额，失败可重试 */
        REFUND_EXECUTE("执行退款", RefundExecuteProcessor.class, false),
        ;

        private final String desc;
        private final Class<? extends PayOrderProcessor> processor;
        /** 入口是否按 id / payNo 预加载支付单：建单时尚无单据、执行退款由退款单定位 */
        private final boolean loadOrder;
    }

    /**
     * 动作统一返回：成功标识 + 提示 + 动作后的支付单 + 各动作自己的额外数据。
     * <p>
     * 各动作差异化的返回值统一放 {@link #data}（如 PREPAY 的 payParams / codeUrl、
     * REFUND / REFUND_EXECUTE 的 refund），新增动作不需要改动返回模型。
     */
    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class ProcessResult {
        private final Boolean success;
        private final String msg;
        /** 动作执行后的支付单 */
        private final PayOrderQueryService.PayOrderDTO order;
        /** 各动作额外返回的数据，key 由动作自行约定 */
        private final Map<String, Object> data;

        public static ProcessResult success(PayOrderQueryService.PayOrderDTO order) {
            return success(order, null);
        }

        public static ProcessResult success(PayOrderQueryService.PayOrderDTO order, Map<String, Object> data) {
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
