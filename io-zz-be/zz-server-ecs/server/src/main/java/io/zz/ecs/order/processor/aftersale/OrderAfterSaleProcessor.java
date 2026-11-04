package io.zz.ecs.order.processor.aftersale;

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

/**
 * 售后单动作处理器：每个 Action 一个 {@code @Component}，由售后动作入口按 Action 分发。
 * <p>
 * 与订单 {@link io.zz.ecs.order.processor.order.OrderProcessor} 同一套范式，承载售后单的
 * 审核 / 寄回 / 退款 / 换货发货等「外部主动发起」的动作。
 * <p>
 * 当前仅提供骨架：{@link Action} 暂未声明具体动作，后续按业务逐项扩展（新增枚举项 + 对应处理器即可）。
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
     * 售后动作枚举：按「审核 / 寄回 / 退款 / 换货发货 / 关闭」等业务逐步扩展。
     * <p>
     * 约定同订单动作：{@code desc} 为动作描述，{@code processor} 指向该动作的处理器，
     * {@code loadAfterSale} 表示入口是否按 id / afterSaleNo 预加载售后单。
     */
    @Getter
    @AllArgsConstructor
    enum Action {
        /** 申请 / 建单：会员发起逆向交易，生成待审核售后单（复用既有 upsert 逻辑） */
        APPLY("申请售后", ApplyAfterSaleProcessor.class, false),
        ;

        private final String desc;
        private final Class<? extends OrderAfterSaleProcessor> processor;
        private final boolean loadAfterSale;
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
