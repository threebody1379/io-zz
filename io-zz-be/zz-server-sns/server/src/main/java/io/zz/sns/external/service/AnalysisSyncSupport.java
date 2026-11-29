package io.zz.sns.external.service;

import io.zz.sns.external.adapter.PlatformAdapter;
import io.zz.sns.external.adapter.PlatformAdapterRegistry;
import io.zz.sns.external.dao.AccountMapper;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.AnalysisSnapshot;
import io.zz.sns.external.entity.ApiLog;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.toolkit.RateLimitRule;
import io.zz.support.common.web.WebOperator;
import io.zz.support.redis.limiter.RateLimiter;
import io.zz.support.redis.limiter.RateLimiterBuilder;
import jakarta.annotation.PostConstruct;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 分析快照同步编排：校验账号 → 平台拉取 → 追加落库 → 调用日志。
 * <p>
 * 快照 append-only，同一统计日可重复采集，保留每次采集的时间序列；
 * 平台不支持的能力由适配器默认拒绝，日志里留下失败记录便于排查。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AnalysisSyncSupport {

    /** 微信 datacube 单次最多查 7 天，统一按最小口径收口 */
    private static final int MAX_RANGE_DAYS = 7;

    private final AccountMapper accountMapper;
    private final PlatformAdapterRegistry adapterRegistry;
    private final ApiLogService apiLogService;
    private final AnalysisService analysisService;
    private final RateLimiterBuilder rateLimiterBuilder;

    private RateLimiter analysisSyncRateLimiter;

    @PostConstruct
    public void initRateLimiter() {
        analysisSyncRateLimiter = rateLimiterBuilder.build("sns-analysis-sync",
                RateLimitRule.builder().permit(30).interval(1).timeUnit(ChronoUnit.MINUTES).build());
    }

    public SyncAnalysisDTO syncAnalysis(SyncAnalysisReq req) {
        Zssert.checkNonNull(req, "同步请求不能为空");
        Zssert.checkNonNull(req.getAccountId(), ResultCode.INVALID_PARAMS, "账号ID不能为空");
        Zssert.checkNonNull(req.getMetricType(), ResultCode.INVALID_PARAMS, "指标类型不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        Account account = accountMapper.selectById(req.getAccountId());
        Zssert.checkNonNull(account, ResultCode.ENTITY_NOT_FOUND, "账号不存在");
        Zssert.check(account.getStatus() == EnableEnum.ENABLE, ResultCode.INVALID_PARAMS, "账号已停用");

        LocalDate begin = req.getStatDate() == null ? LocalDate.now().minusDays(1) : req.getStatDate();
        LocalDate end = req.getEndDate() == null ? begin : req.getEndDate();
        Zssert.check(!end.isBefore(begin), ResultCode.INVALID_PARAMS, "结束日期不能早于开始日期");
        long days = ChronoUnit.DAYS.between(begin, end) + 1;
        Zssert.check(days <= MAX_RANGE_DAYS, ResultCode.INVALID_PARAMS,
                "单次最多同步 %s 天分析数据", MAX_RANGE_DAYS);

        Zssert.isTrue(analysisSyncRateLimiter == null
                        || analysisSyncRateLimiter.tryAcquire(account.getId()),
                ResultCode.OPERATE_TOO_FREQUENTLY, "账号分析同步调用过于频繁");

        PlatformAdapter adapter = adapterRegistry.getAdapter(account.getPlatform());
        Zssert.isTrue(adapter.supported(), ResultCode.INVALID_PARAMS,
                "平台[" + account.getPlatform() + "]分析同步尚未接入");

        long start = System.currentTimeMillis();
        ApiLog.Status status = ApiLog.Status.SUCCESS;
        String error = null;
        try {
            List<PlatformAdapter.AnalysisDTO> fetched = adapter.fetchAnalysis(account,
                    PlatformAdapter.AnalysisQuery.builder()
                            .metricType(req.getMetricType())
                            .statDate(begin)
                            .endDate(end)
                            .build());
            List<AnalysisSnapshot> snapshots = CollectionUtils.isEmpty(fetched)
                    ? List.<AnalysisSnapshot>of()
                    : fetched.stream()
                            .filter(item -> item != null && item.getStatDate() != null)
                            .<AnalysisSnapshot>map(item -> AnalysisSnapshot.builder()
                                    .platform(account.getPlatform())
                                    .accountId(account.getId())
                                    .metricType(item.getMetricType() == null
                                            ? req.getMetricType() : item.getMetricType())
                                    .statDate(item.getStatDate())
                                    .collectTime(item.getCollectTime() == null
                                            ? LocalDateTime.now() : item.getCollectTime())
                                    .metrics(item.getMetrics())
                                    .build())
                            .toList();
            int inserted = analysisService.insertSnapshots(snapshots, req.getOperator());
            return SyncAnalysisDTO.builder()
                    .accountId(account.getId())
                    .platform(account.getPlatform())
                    .metricType(req.getMetricType())
                    .statDateFrom(begin)
                    .statDateTo(end)
                    .collected(fetched == null ? 0 : fetched.size())
                    .inserted(inserted)
                    .build();
        } catch (BusinessException e) {
            status = ApiLog.Status.FAILURE;
            error = e.getMessage();
            throw e;
        } catch (Exception e) {
            status = ApiLog.Status.FAILURE;
            error = e.getMessage();
            throw ResultCode.NETWORK_FAILURE.toException("分析数据同步失败", e);
        } finally {
            apiLogService.record(ApiLogService.RecordReq.builder()
                    .platform(account.getPlatform())
                    .accountId(account.getId())
                    .api(ApiLogService.API_FETCH_ANALYSIS)
                    .requestSummary(String.format("metricType=%s,begin=%s,end=%s",
                            req.getMetricType(), begin, end))
                    .status(status)
                    .costMs((int) (System.currentTimeMillis() - start))
                    .error(error)
                    .operator(req.getOperator())
                    .build());
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SyncAnalysisReq {
        Long accountId;
        AnalysisSnapshot.MetricType metricType;
        /** 开始日期；不传默认昨天（平台数据 T+1） */
        LocalDate statDate;
        /** 结束日期；不传与 statDate 相同 */
        LocalDate endDate;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SyncAnalysisDTO {
        Long accountId;
        Account.Platform platform;
        AnalysisSnapshot.MetricType metricType;
        LocalDate statDateFrom;
        LocalDate statDateTo;
        /** 平台返回的数据点数 */
        Integer collected;
        /** 实际落库条数 */
        Integer inserted;
    }
}
