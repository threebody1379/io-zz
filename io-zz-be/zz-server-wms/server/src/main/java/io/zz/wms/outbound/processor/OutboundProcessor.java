package io.zz.wms.outbound.processor;

import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.outbound.domain.CheckTask;
import io.zz.wms.outbound.domain.PickTask;
import io.zz.wms.outbound.processor.impl.AllocateProcessor;
import io.zz.wms.outbound.processor.impl.CancelProcessor;
import io.zz.wms.outbound.processor.impl.CheckProcessor;
import io.zz.wms.outbound.processor.impl.CompleteProcessor;
import io.zz.wms.outbound.processor.impl.PickProcessor;
import io.zz.wms.outbound.processor.impl.ShipProcessor;
import io.zz.wms.outbound.service.OutboundService;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 出库动作处理器：每个 Action 一个 {@code @Component}，由 {@link OutboundService#process} 按 Action 分发。
 * <p>
 * 与 core 的 StockProcessor / inbound 的 InboundProcessor 同构：入口预加载单据，参数由处理器自己声明
 * Param 解析，所有处理器共用 {@link ProcessContext}，整体运行在 service 的事务内；
 * 处理器抛异常表达失败，{@code success=false} 由入口统一转业务异常。
 */
public interface OutboundProcessor {

    ProcessResult process(ProcessContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessContext {
        private Action action;
        /** 入口按 orderId 预加载的当前出库单 */
        private OutboundService.OutboundOrderDTO order;
        /** 动作参数：请求体原样传入 */
        private Map<String, Object> params;
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(action, "处理动作不能为空");
            Zssert.checkNonNull(operator, "操作人不能为空");
        }

        public OutboundService.OutboundOrderDTO requireOrder() {
            Zssert.checkNonNull(order, "出库单不能为空");
            return order;
        }

        /** 解析本动作参数：只声明自己需要的字段，多余字段自动忽略。 */
        public <T> T params(Class<T> type) {
            return JsonUtil.convert(Optional.ofNullable(params).orElse(Map.of()), type);
        }
    }

    @Getter
    @AllArgsConstructor
    enum Action {
        ALLOCATE("分配库存", AllocateProcessor.class),
        PICK("拣货", PickProcessor.class),
        CHECK("复核", CheckProcessor.class),
        SHIP("发货", ShipProcessor.class),
        COMPLETE("完成", CompleteProcessor.class),
        CANCEL("取消", CancelProcessor.class),
        ;

        private final String desc;
        private final Class<? extends OutboundProcessor> processor;
    }

    /** 动作统一返回；data 固定为 ActionDTO（库存动作额外带 ChangeDTO）。 */
    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class ProcessResult {
        private final Boolean success;
        private final String msg;
        private final Object data;

        public static ProcessResult success(Object data) {
            return ProcessResult.builder().success(true).data(data).build();
        }

        public static ProcessResult fail(String msg) {
            return ProcessResult.builder().success(false).msg(msg).build();
        }

        public <T> T data(Class<T> type) {
            Zssert.checkNonNull(type, "结果类型不能为空");
            return type.isInstance(data) ? type.cast(data) : JsonUtil.convert(data, type);
        }
    }

    /** 出库动作统一出参：推进后的单据、本次操作的任务与库存动作返回。 */
    @Data
    @Builder(toBuilder = true)
    @NoArgsConstructor
    @AllArgsConstructor
    class ActionDTO {
        private OutboundService.OutboundOrderDTO order;
        private PickTask pickTask;
        private CheckTask checkTask;
        private List<StockProcessor.ChangeDTO> changes;
    }
}
