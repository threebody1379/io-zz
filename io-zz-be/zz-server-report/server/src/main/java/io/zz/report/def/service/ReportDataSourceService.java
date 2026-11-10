package io.zz.report.def.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.report.def.support.DataSourceTestResult;
import io.zz.report.def.entity.DataSourceType;
import io.zz.report.def.entity.ReportDataSource;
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
 * 报表数据源维护：数据源配置会被同步给润乾 SPL 引擎，SPL 里用 {@code connect("code")} 引用。
 */
public interface ReportDataSourceService {

    IPage<ReportDataSourceDTO> page(PageReq pageReq);

    List<ReportDataSourceDTO> list(ListReq listReq);

    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /** 连接测试：支持已保存数据源（id）与未保存表单（直接传连接参数） */
    DataSourceTestResult testConnection(TestConnectionReq testConnectionReq);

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
        DataSourceType type;
        EnableEnum status;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<ReportDataSource, Long>> orderByAsc;

        public QueryWrapper<ReportDataSource> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, ReportDataSource.class);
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
        ReportDataSource dataSource;
        /** 需要显式置空的实体属性名（password 不允许置空） */
        List<String> updateNullFields;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        ReportDataSourceDTO dataSource;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ReportDataSourceDTO extends ReportDataSource {
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class TestConnectionReq {
        /** 已保存的数据源 id；为空时直接用下面的连接参数测试 */
        Long id;
        DataSourceType type;
        String host;
        Integer port;
        String databaseName;
        String jdbcUrl;
        String driverClass;
        String username;
        /** 为空表示沿用已保存数据源的密码 */
        String password;
        String testQuery;
    }
}
