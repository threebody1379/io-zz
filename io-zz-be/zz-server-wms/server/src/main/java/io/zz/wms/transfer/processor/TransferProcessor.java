package io.zz.wms.transfer.processor;

import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.transfer.processor.impl.CancelProcessor;
import io.zz.wms.transfer.processor.impl.CompleteProcessor;
import io.zz.wms.transfer.processor.impl.ReceiveProcessor;
import io.zz.wms.transfer.processor.impl.ShipProcessor;
import io.zz.wms.transfer.processor.impl.TransitProcessor;
import io.zz.wms.transfer.service.TransferService;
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
 * 调拨动作处理器：每个 Action 一个 {@code @Component}，由 {@link TransferService#process} 按 Action 分发。
 * <p>
 * 入口预加载单据、参数由处理器自己声明 Param 解析，所有处理器共用 {@link ProcessContext}，
 * 整体运行在 service 的事务内；处理器抛异常表达失败，{@code success=false} 由入口统一转业务异常。
 */
public interface TransferProcessor {

    ProcessResult process(ProcessContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessContext {
        private Action action;
        /** 入口按 orderId 预加载的当前调拨单 */
        private TransferService.TransferOrderDTO order;
        /** 动作参数：请求体原样传入 */
        private Map<String, Object> params;
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(action, "处理动作不能为空");
            Zssert.checkNonNull(operator, "操作人不能为空");
        }

        public TransferService.TransferOrderDTO requireOrder() {
            Zssert.checkNonNull(order, "调拨单不能为空");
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
        SHIP("发运", ShipProcessor.class),
        TRANSIT("在途", TransitProcessor.class),
        RECEIVE("收货", ReceiveProcessor.class),
        COMPLETE("完成", CompleteProcessor.class),
        CANCEL("取消", CancelProcessor.class),
        ;

        private final String desc;
        private final Class<? extends TransferProcessor> processor;
    }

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

    /** 调拨动作统一出参：推进后的单据与库存变更（发运为双端，收货为上架单端）。 */
    @Data
    @Builder(toBuilder = true)
    @NoArgsConstructor
    @AllArgsConstructor
    class ActionDTO {
        private TransferService.TransferOrderDTO order;
        private List<StockProcessor.TransferDTO> transferChanges;
        private List<StockProcessor.ChangeDTO> stockChanges;
    }
}
