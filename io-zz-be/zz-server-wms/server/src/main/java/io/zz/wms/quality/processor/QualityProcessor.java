package io.zz.wms.quality.processor;

import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockFreezeService;
import io.zz.wms.quality.domain.QualityDisposition;
import io.zz.wms.quality.domain.QualityInspection;
import io.zz.wms.quality.processor.impl.DisposeProcessor;
import io.zz.wms.quality.processor.impl.ExecuteProcessor;
import io.zz.wms.quality.processor.impl.JudgeProcessor;
import io.zz.wms.quality.processor.impl.RecheckProcessor;
import io.zz.wms.quality.service.QualityTaskService;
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
 * 质检动作处理器：每个 Action 一个 {@code @Component}，由 {@link QualityTaskService#process} 按 Action 分发。
 * <p>
 * 入口预加载任务，参数由处理器自己声明 Param 解析；判定触发的冻结 / 解冻由 core 的 StockService
 * 在同一事务内完成，处理器抛异常表达失败。
 */
public interface QualityProcessor {

    ProcessResult process(ProcessContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessContext {
        private Action action;
        /** 入口按 taskId 预加载的当前质检任务 */
        private QualityTaskService.QualityTaskDTO task;
        /** 动作参数：请求体原样传入 */
        private Map<String, Object> params;
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(action, "处理动作不能为空");
            Zssert.checkNonNull(operator, "操作人不能为空");
        }

        public QualityTaskService.QualityTaskDTO requireTask() {
            Zssert.checkNonNull(task, "质检任务不能为空");
            return task;
        }

        /** 解析本动作参数：只声明自己需要的字段，多余字段自动忽略。 */
        public <T> T params(Class<T> type) {
            return JsonUtil.convert(Optional.ofNullable(params).orElse(Map.of()), type);
        }
    }

    @Getter
    @AllArgsConstructor
    enum Action {
        JUDGE("初检判定", JudgeProcessor.class),
        RECHECK("再检验（复检 / 挑选 / 返工后复检）", RecheckProcessor.class),
        DISPOSE("不合格处置申请", DisposeProcessor.class),
        EXECUTE("处置执行", ExecuteProcessor.class),
        ;

        private final String desc;
        private final Class<? extends QualityProcessor> processor;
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

    /** 质检动作统一出参：推进后的任务、本次产出记录、涉及的冻结单与库存流水。 */
    @Data
    @Builder(toBuilder = true)
    @NoArgsConstructor
    @AllArgsConstructor
    class ActionDTO {
        private QualityTaskService.QualityTaskDTO task;
        private QualityInspection inspection;
        private QualityDisposition disposition;
        private StockFreezeService.StockFreezeDTO freeze;
        private List<StockProcessor.ChangeDTO> changes;
    }
}
