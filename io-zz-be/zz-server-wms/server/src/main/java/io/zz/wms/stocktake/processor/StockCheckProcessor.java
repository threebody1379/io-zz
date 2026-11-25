package io.zz.wms.stocktake.processor;

import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.wms.core.service.StockRecordService;
import io.zz.wms.stocktake.processor.impl.CancelProcessor;
import io.zz.wms.stocktake.processor.impl.CompleteProcessor;
import io.zz.wms.stocktake.processor.impl.ConfirmProcessor;
import io.zz.wms.stocktake.processor.impl.CountProcessor;
import io.zz.wms.stocktake.processor.impl.GenerateProcessor;
import io.zz.wms.stocktake.processor.impl.RecountProcessor;
import io.zz.wms.stocktake.service.StockCheckService;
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
 * 盘点动作处理器：每个 Action 一个 {@code @Component}，由 {@link StockCheckService#process} 按 Action 分发。
 * <p>
 * 与 core 的 StockProcessor 同构：入口预加载盘点单、参数由处理器自己声明 Param 解析，
 * 所有处理器共用 {@link ProcessContext}，整体运行在 service 的事务内；
 * 处理器抛异常表达失败，{@code success=false} 由入口统一转业务异常。
 */
public interface StockCheckProcessor {

    ProcessResult process(ProcessContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessContext {
        private Action action;
        /** 入口按 checkId 预加载的当前盘点单 */
        private StockCheckService.StockCheckDTO check;
        /** 动作参数：请求体原样传入 */
        private Map<String, Object> params;
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(action, "处理动作不能为空");
            Zssert.checkNonNull(operator, "操作人不能为空");
        }

        public StockCheckService.StockCheckDTO requireCheck() {
            Zssert.checkNonNull(check, "盘点单不能为空");
            return check;
        }

        /** 解析本动作参数：只声明自己需要的字段，多余字段自动忽略。 */
        public <T> T params(Class<T> type) {
            return JsonUtil.convert(Optional.ofNullable(params).orElse(Map.of()), type);
        }
    }

    @Getter
    @AllArgsConstructor
    enum Action {
        GENERATE("生成盘点明细", GenerateProcessor.class),
        COUNT("录入实盘", CountProcessor.class),
        RECOUNT("复盘", RecountProcessor.class),
        CONFIRM("差异确认", ConfirmProcessor.class),
        COMPLETE("完成", CompleteProcessor.class),
        CANCEL("取消", CancelProcessor.class),
        ;

        private final String desc;
        private final Class<? extends StockCheckProcessor> processor;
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

    /** 盘点动作统一出参：推进后的单据、实时差异与 ADJUST 流水（仅确认有）。 */
    @Data
    @Builder(toBuilder = true)
    @NoArgsConstructor
    @AllArgsConstructor
    class ActionDTO {
        private StockCheckService.StockCheckDTO check;
        private List<StockCheckService.ItemDiffDTO> diffs;
        private List<StockRecordService.StockRecordDTO> changes;
    }
}
