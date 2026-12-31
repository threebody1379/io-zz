package io.zz.report.def.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.report.def.entity.ReportDef;
import io.zz.report.def.service.ReportDatasetService;
import io.zz.report.engine.SplResult;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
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
 * 报表定义查询/维护与 SPL 数据集执行。请求/返回模型一律定义在 Service 接口内部。
 */
public interface ReportDefService {

    IPage<ReportDefDTO> page(PageReq pageReq);

    List<ReportDefDTO> list(ListReq listReq);

    /** 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /** 执行报表：取报表引用的数据集执行（DSL → SPL），只读，不发事件 */
    ReportResult execute(ExecuteReq executeReq);

    /**
     * 异步导出列表报表：后台生成 Excel 并上传 OSS，成功后回写 DTS 任务。
     *
     * @return DTS 任务 id，调用方凭此在下载中心查看进度与下载地址
     */
    Long exportAsync(ExecuteReq executeReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String code;
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        // 报表分类：按动态分类（report_category）过滤
        Long categoryId;
        /** 主数据集ID（report_dataset.id） */
        Long datasetId;
        EnableEnum status;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<ReportDef, Long>> orderByAsc;
        /**
         * 是否一并返回本报表展示配置引用的数据集（按 id 去重），用于分享页字段显示名。
         * 列表报表为主数据集；大屏为画布各组件引用的数据集。默认不返回，避免无谓查询。
         */
        @CriteriaField(ignore = true)
        Boolean needDatasets;

        public QueryWrapper<ReportDef> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, ReportDef.class);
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
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        ReportDef reportDef;
        /** 需要显式置空的实体属性名（updateById 会忽略 null 字段） */
        List<String> updateNullFields;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        ReportDefDTO reportDef;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ReportDefDTO extends ReportDef {
        /**
         * needDatasets=true 时填充：本报表展示配置引用的数据集（按 id 去重），用于字段显示名。
         */
        List<ReportDatasetService.ReportDatasetDTO> datasets;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ExecuteReq {
        /** id / code 二选一，定位报表定义 */
        Long id;
        String code;
        /**
         * 数据集ID：大屏组件按自身引用的数据集取数时传；
         * 不传则用报表的主数据集（report_def.dataset_id）。
         * 传入时必须被本报表的展示配置引用，避免越权执行任意数据集。
         */
        Long datasetId;
        /** DSL 命名参数：DSL 中 filter.param 引用 */
        Map<String, Object> params;
        /** 手写 SPL 的位置参数，按 ? 出现顺序绑定 */
        List<Object> args;
        /** 最大返回行数（不能超过引擎配置的 maxRows） */
        Integer limitSize;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ReportResult {
        String code;
        String name;
        ReportDef.ReportMode mode;
        List<SplResult.ColumnMeta> columns;
        List<Map<String, Object>> rows;
        Integer rowCount;
        Long elapsedMillis;
    }
}
