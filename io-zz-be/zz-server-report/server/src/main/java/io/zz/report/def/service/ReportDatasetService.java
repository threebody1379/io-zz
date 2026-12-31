package io.zz.report.def.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.report.def.entity.ReportDataset;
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
 * 报表数据集：可复用查询定义的维护与执行（列表报表、大屏图表共用同一份数据集）。
 */
public interface ReportDatasetService {

    IPage<ReportDatasetDTO> page(PageReq pageReq);

    List<ReportDatasetDTO> list(ListReq listReq);

    /** 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /** 按已保存数据集执行查询：dsl → SPL 或手写 SPL，只读 */
    SplResult execute(ExecuteReq executeReq);

    /** 按 id 取启用中的数据集，返回实体（报表执行时内部使用） */
    ReportDataset requireEnabled(Long id);

    /** 按 id 取数据集（不校验状态，报表保存时校验引用） */
    ReportDataset requireById(Long id);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String code;
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        /** 数据集分类：复用动态分类（report_category） */
        Long categoryId;
        /** 数据源编码 */
        String dataSource;
        EnableEnum status;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<ReportDataset, Long>> orderByAsc;

        public QueryWrapper<ReportDataset> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, ReportDataset.class);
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
        ReportDataset dataset;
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
        ReportDatasetDTO dataset;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ReportDatasetDTO extends ReportDataset {
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ExecuteReq {
        /** id / code 二选一，定位数据集 */
        Long id;
        String code;
        /** DSL 命名参数：DSL 中 filter.param 引用 */
        Map<String, Object> params;
        /** 手写 SPL 的位置参数，按 ? 出现顺序绑定 */
        List<Object> args;
        /** 最大返回行数（不能超过引擎配置的 maxRows） */
        Integer limitSize;
    }
}
