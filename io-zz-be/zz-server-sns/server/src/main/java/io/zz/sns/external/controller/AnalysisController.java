package io.zz.sns.external.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.AnalysisSnapshot;
import io.zz.sns.external.service.AnalysisService;
import io.zz.sns.external.service.AnalysisSyncSupport;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 分析快照接口：只读查询 + 平台手动同步，不提供手工新增 / 修改。
 * 服务内路径 /analysis/**，网关前缀 /sns/**。
 */
@RestController
@RequestMapping("/analysis")
@RequiredArgsConstructor
public class AnalysisController {
    private final AnalysisService analysisService;
    private final AnalysisSyncSupport analysisSyncSupport;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> platforms = Arrays.stream(Account.Platform.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> metricTypes = Arrays.stream(AnalysisSnapshot.MetricType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> metricKeys = Arrays.stream(AnalysisSnapshot.MetricKey.values())
                .map(e -> WebOption.builder().code(e.getKey()).name(e.getDesc()).build())
                .toList();
        return Map.of("platforms", platforms, "metricTypes", metricTypes, "metricKeys", metricKeys);
    }

    @PostMapping("/page")
    public IPage<AnalysisService.AnalysisSnapshotDTO> page(
            @RequestBody AnalysisService.PageReq req) {
        return analysisService.page(req);
    }

    @PostMapping("/list")
    public List<AnalysisService.AnalysisSnapshotDTO> list(
            @RequestBody AnalysisService.ListReq req) {
        return analysisService.list(req);
    }

    @PostMapping("/detail")
    public AnalysisService.AnalysisSnapshotDTO detail(@RequestBody AnalysisService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return analysisService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    /** 每种指标类型的最新一条快照 */
    @PostMapping("/latest")
    public List<AnalysisService.AnalysisSnapshotDTO> latest(@RequestBody AnalysisService.ListReq req) {
        return analysisService.latest(req);
    }

    @PostMapping("/sync")
    public AnalysisSyncSupport.SyncAnalysisDTO sync(@RequestBody SyncReq req, WebOperator operator) {
        return analysisSyncSupport.syncAnalysis(req.toReq(operator));
    }

    @Data
    static class SyncReq {
        Long accountId;
        AnalysisSnapshot.MetricType metricType;
        /** 开始日期；不传默认昨天 */
        LocalDate statDate;
        /** 结束日期；不传与 statDate 相同 */
        LocalDate endDate;

        public AnalysisSyncSupport.SyncAnalysisReq toReq(WebOperator operator) {
            return AnalysisSyncSupport.SyncAnalysisReq.builder()
                    .accountId(accountId)
                    .metricType(metricType)
                    .statDate(statDate)
                    .endDate(endDate)
                    .operator(operator)
                    .build();
        }
    }
}
