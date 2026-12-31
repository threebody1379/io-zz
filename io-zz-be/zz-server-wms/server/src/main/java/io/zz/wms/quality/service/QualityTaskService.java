package io.zz.wms.quality.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.service.StockFreezeService;
import io.zz.wms.quality.domain.QualityDisposition;
import io.zz.wms.quality.domain.QualityInspection;
import io.zz.wms.quality.domain.QualityTask;
import io.zz.wms.quality.domain.QualityTask.QualityResult;
import io.zz.wms.quality.processor.QualityProcessor;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 质检任务服务：任务 CRUD + 判定动作分发，业务编排在 {@link QualityProcessor} 中。
 * <p>
 * 任务只承载质检流程；不合格冻结与复检合格解冻由 core 的库存动作完成，
 * 本服务通过 {@code freezeId} 追溯冻结单，不重复维护冻结真值。
 */
public interface QualityTaskService {

    IPage<QualityTaskDTO> page(PageReq req);

    List<QualityTaskDTO> list(ListReq req);

    /** 创建 / 修改待检任务；已判定任务不可编辑。 */
    UpsertDTO upsert(UpsertReq req);

    /** 统一动作入口：按 Action 取处理器（同事务），处理器异常表达失败。 */
    QualityProcessor.ProcessResult process(ProcessReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String code;
        QualityTask.SourceType sourceType;
        Long sourceId;
        String sourceNo;
        Long warehouseId;
        Long lpnId;
        Long skuId;
        QualityResult result;
        QualityTask.TaskStatus status;
        QualityTask.CloseType closeType;
        Long freezeId;

        @CriteriaField(ignore = true)
        Boolean needFreeze;
        /** 是否装配执行流水（source_type = QUALITY_TASK + source_id = 任务 id） */
        @CriteriaField(ignore = true)
        Boolean needRecords;
        /** 是否装配检验记录（每轮一条，按 round 升序） */
        @CriteriaField(ignore = true)
        Boolean needInspections;
        /** 是否装配不合格处置记录（按 id 升序） */
        @CriteriaField(ignore = true)
        Boolean needDispositions;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<QualityTask, ?>> orderByAsc;

        public QueryWrapper<QualityTask> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, QualityTask.class);
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;
        @CriteriaField(ignore = true)
        Integer pageSize;
        @CriteriaField(ignore = true)
        List<String> sort;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        QualityTask task;
        List<String> updateNullFields;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        QualityTaskDTO task;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessReq {
        QualityProcessor.Action action;
        /** 入口按该 id 预加载质检任务 */
        Long taskId;
        /** 动作参数：请求体原样传入，处理器按需解析自己的 Param */
        Map<String, Object> params;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class QualityTaskDTO extends QualityTask {
        /** 关联冻结单当前态；冻结数量真值以冻结单为准 */
        StockFreezeService.StockFreezeDTO freeze;
        List<StockRecord> stockRecords;
        /** 各轮检验记录（按 round 升序）；结论真值来源 */
        List<QualityInspection> inspections;
        /** 不合格处置记录（按 id 升序） */
        List<QualityDisposition> dispositions;
    }
}
