package io.zz.sns.external.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.AnalysisSnapshot;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 分析指标快照：append-only，只提供 page / list / latest / 批量 insert，无 upsert、无事件。
 * <p>
 * 数据由平台同步产生；业务查询只读本地快照，不依赖第三方接口可用性。
 * 本表有 tenant_id，查询由 MyBatis-Plus 租户拦截器自动收口。
 */
public interface AnalysisService {

    IPage<AnalysisSnapshotDTO> page(PageReq req);

    List<AnalysisSnapshotDTO> list(ListReq req);

    /** 每种 metricType 取最新一条快照（先按 statDate / collectTime 倒序再去重） */
    List<AnalysisSnapshotDTO> latest(ListReq req);

    /** 同步编排专用：批量追加快照，不带 id 更新语义 */
    int insertSnapshots(List<AnalysisSnapshot> snapshots, WebOperator operator);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        /** 按账号收口 */
        Long accountId;

        Account.Platform platform;

        AnalysisSnapshot.MetricType metricType;

        @CriteriaField(field = "metricType", operator = Operator.IN)
        Set<AnalysisSnapshot.MetricType> metricTypes;

        @CriteriaField(field = "statDate", operator = Operator.GE)
        LocalDate statDateFrom;

        @CriteriaField(field = "statDate", operator = Operator.LE)
        LocalDate statDateTo;

        @CriteriaField(field = "collectTime", operator = Operator.GE)
        LocalDateTime collectTimeFrom;

        @CriteriaField(field = "collectTime", operator = Operator.LT)
        LocalDateTime collectTimeTo;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<AnalysisSnapshot, ?>> orderByDesc;

        public QueryWrapper<AnalysisSnapshot> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, AnalysisSnapshot.class);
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
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class AnalysisSnapshotDTO extends AnalysisSnapshot {
    }
}
