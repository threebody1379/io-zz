package io.zz.report.def.controller;

import io.zz.infra.shorturl.ShortUrlApi;
import io.zz.report.def.entity.ReportDef;
import io.zz.report.def.service.ReportDatasetService;
import io.zz.report.def.service.ReportDefService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.web.WebOption;
import io.zz.support.common.web.WebOperator;
import io.zz.support.web.context.IgnoreAuth;
import io.zz.support.web.log.ApiOplog;
import io.zz.support.web.log.IgnoreApiConsoleLog;
import io.zz.support.web.log.IgnoreType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hashids.Hashids;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 报表对外分享接口（无表方案）。网关 /report/** 剥掉前缀后落到服务内 /share/**。
 * <ul>
 *   <li>生成：把分享参数编码进 code，再借基础服务短链接口缩短为 shortUrl；</li>
 *   <li>预览/执行：免登录，解码 code 还原参数，校验有效期后读取报表并取数。</li>
 * </ul>
 * 分享令牌把 tenantId/reportId/刷新间隔/过期时间 编码进 code（Hashids + 服务端盐，防伪造）；
 * 令牌本身即授权，过期时间到后自动失效；旋转 {@code report.share.salt} 可让所有旧 code 失效。
 */
@RestController
@RequestMapping("/share")
public class ReportShareController {

    private static final String SHORT_URL_RULE_CODE = "REPORT_SHARE";
    /** 刷新频率下限（秒） */
    public static final int MIN_REFRESH_INTERVAL = 30;
    /** 编码版本，便于未来调整格式 */
    private static final int VERSION = 1;

    private final ReportDefService reportDefService;
    private final ShortUrlApi shortUrlApi;
    private final Hashids hashids;

    public ReportShareController(
            ReportDefService reportDefService,
            ShortUrlApi shortUrlApi,
            @Value("${report.share.salt:io-zz-report-share-salt}") String salt) {
        this.reportDefService = reportDefService;
        this.shortUrlApi = shortUrlApi;
        // 最小长度 8 + 自定义字母表，降低可猜测性
        this.hashids = new Hashids(salt, 8,
                "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ1234567890");
    }

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("statuses", statuses, "refreshMin", MIN_REFRESH_INTERVAL);
    }

    /**
     * 生成分享链接：把分享参数编码为 code，并借基础服务短链接口缩短。
     */
    @PostMapping("/short-link")
    public ShareShortLinkDTO shortLink(@RequestBody @Validated ShortLinkReq req, WebOperator operator) {
        Long expireAtEpoch = req.resolveExpireAtEpoch();
        String code = encode(operator.getTenantId(), req.getReportId(), req.getRefreshInterval(), expireAtEpoch);
        ShortUrlApi.GetResp resp = shortUrlApi.get(ShortUrlApi.GetReq.builder()
                .ruleCode(SHORT_URL_RULE_CODE)
                .path("/share/report/" + code)
                .build());
        return ShareShortLinkDTO.builder()
                .code(code)
                .shortUrl(resp.getShortUrl())
                .expireAt(req.getExpireAt())
                .build();
    }

    @IgnoreAuth
    @IgnoreApiConsoleLog
    @ApiOplog(ignoreTypes = {IgnoreType.BOTH})
    @PostMapping("/public/view")
    public ShareViewDTO publicView(@RequestBody PublicViewReq req) {
        ShareCode code = decode(req.getCode());
        return withTenant(code.tenantId(), () -> {
            ReportDefService.ReportDefDTO def = reportDefService.list(
                            ReportDefService.ListReq.builder().id(code.reportId()).limitSize(1)
                                    .needDatasets(true).build())
                    .stream().findFirst()
                    .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("报表不存在"));
            Zssert.check(def.getStatus() == EnableEnum.ENABLE, ResultCode.ENTITY_NOT_FOUND, "报表已停用");
            return ShareViewDTO.builder()
                    .def(def)
                    .datasets(def.getDatasets())
                    .refreshInterval(code.refreshInterval())
                    .expireAt(code.expireAt())
                    .mode(def.getMode())
                    .build();
        });
    }

    @IgnoreAuth
    @IgnoreApiConsoleLog
    @ApiOplog(ignoreTypes = {IgnoreType.BOTH})
    @PostMapping("/public/execute")
    public ReportDefService.ReportResult publicExecute(@RequestBody PublicExecuteReq req) {
        ShareCode code = decode(req.getCode());
        return withTenant(code.tenantId(), () -> reportDefService.execute(ReportDefService.ExecuteReq.builder()
                .id(code.reportId())
                .datasetId(req.getDatasetId())
                .params(req.getParams())
                .args(req.getArgs())
                .limitSize(req.getLimitSize())
                .build()));
    }

    /** 匿名请求默认落在 SYS_TENANT，临时切到 code 内嵌的租户去读报表，执行完恢复 */
    private <T> T withTenant(long tenantId, java.util.function.Supplier<T> action) {
        DataIsolationContext.init(tenantId);
        try {
            return action.get();
        } finally {
            DataIsolationContext.clear();
        }
    }

    /** 生成分享令牌：把 tenantId/reportId/刷新间隔/过期时间 编码进 code */
    private String encode(long tenantId, long reportId, int refreshInterval, Long expireAtEpochSec) {
        Zssert.check(refreshInterval >= MIN_REFRESH_INTERVAL, ResultCode.INVALID_PARAMS,
                "刷新频率最低 " + MIN_REFRESH_INTERVAL + " 秒");
        long expire = expireAtEpochSec == null ? 0L : expireAtEpochSec;
        return hashids.encode(VERSION, tenantId, reportId, refreshInterval, expire);
    }

    /** 解析分享令牌：校验格式、刷新频率、有效期 */
    private ShareCode decode(String code) {
        Zssert.checkStringNotEmpty(code, "分享令牌不能为空");
        long[] numbers = hashids.decode(code);
        Zssert.check(numbers != null && numbers.length == 5, ResultCode.ENTITY_NOT_FOUND,
                "分享不存在或已失效");
        int version = (int) numbers[0];
        long tenantId = numbers[1];
        long reportId = numbers[2];
        int refreshInterval = (int) numbers[3];
        long expire = numbers[4];
        Zssert.check(version == VERSION, ResultCode.ENTITY_NOT_FOUND, "分享不存在或已失效");
        Zssert.check(reportId > 0, ResultCode.ENTITY_NOT_FOUND, "分享不存在或已失效");
        Zssert.check(refreshInterval >= MIN_REFRESH_INTERVAL, ResultCode.INVALID_PARAMS,
                "分享参数非法");

        LocalDateTime expireAt = expire > 0
                ? LocalDateTime.ofInstant(Instant.ofEpochSecond(expire), ZoneId.systemDefault())
                : null;
        if (expireAt != null && expireAt.isBefore(LocalDateTime.now())) {
            throw ResultCode.ENTITY_NOT_FOUND.toException("分享不存在或已失效");
        }
        return new ShareCode(tenantId, reportId, refreshInterval, expireAt);
    }

    /** 解码后的分享参数 */
    private record ShareCode(
            long tenantId,
            long reportId,
            int refreshInterval,
            LocalDateTime expireAt
    ) {
    }

    @Data
    static class ShortLinkReq {
        /** 被分享的报表ID（report_def.id） */
        Long reportId;
        /** 刷新频率（秒），最低 30，缺省 30 */
        Integer refreshInterval;
        /** 有效期至（null 长期有效） */
        LocalDateTime expireAt;

        public int getRefreshInterval() {
            return refreshInterval == null ? MIN_REFRESH_INTERVAL : refreshInterval;
        }

        public Long resolveExpireAtEpoch() {
            return expireAt == null ? null : expireAt.atZone(ZoneId.systemDefault())
                    .toEpochSecond();
        }
    }

    @Data
    static class PublicViewReq {
        String code;
    }

    @Data
    static class PublicExecuteReq {
        String code;
        Long datasetId;
        Map<String, Object> params;
        List<Object> args;
        Integer limitSize;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    static class ShareShortLinkDTO {
        /** 分享令牌（长链参数） */
        String code;
        /** 短链完整 URL */
        String shortUrl;
        /** 有效期至（透传，便于前端展示） */
        LocalDateTime expireAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    static class ShareViewDTO {
        ReportDefService.ReportDefDTO def;
        List<ReportDatasetService.ReportDatasetDTO> datasets;
        Integer refreshInterval;
        LocalDateTime expireAt;
        ReportDef.ReportMode mode;
    }
}
