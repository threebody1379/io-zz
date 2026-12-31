package io.zz.sns.external.service;

import com.google.common.collect.Lists;
import io.zz.sns.external.adapter.PlatformAdapter;
import io.zz.sns.external.adapter.PlatformAdapterRegistry;
import io.zz.sns.external.dao.AccountMapper;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.ApiLog;
import io.zz.sns.external.entity.Fan;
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
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 粉丝同步支撑：平台分页拉取、批量落库、限流与调用日志，以及平台事件入口。
 * <p>
 * 单条写入走 {@link FanService#upsert}，批量同步走 {@link FanService#upsertBatch}：
 * 按批查差集后只提交新增记录，内存恒定在单批大小。
 * 定时同步只新增、不删改状态：关注 / 取关由事件入口驱动，避免分页未覆盖时误判取关。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FanSyncSupport {

    /** 单批写入条数：控制内存占用与 SQL 包大小 */
    private static final int BATCH_SIZE = 500;

    private final AccountMapper accountMapper;
    private final PlatformAdapterRegistry adapterRegistry;
    private final ApiLogService apiLogService;
    private final FanService fanService;
    private final RateLimiterBuilder rateLimiterBuilder;

    private RateLimiter fanSyncRateLimiter;

    @PostConstruct
    public void initRateLimiter() {
        // 按账号限流：单个账号每分钟最多 60 次平台调用，避免触发平台风控
        fanSyncRateLimiter = rateLimiterBuilder.build("sns-fan-sync",
                RateLimitRule.builder().permit(60).interval(1).timeUnit(ChronoUnit.MINUTES).build());
    }

    public SyncFansDTO syncFans(SyncFansReq req) {
        Zssert.checkNonNull(req, "同步请求不能为空");
        Zssert.checkNonNull(req.getAccountId(), ResultCode.INVALID_PARAMS, "账号ID不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        Account account = accountMapper.selectById(req.getAccountId());
        Zssert.checkNonNull(account, ResultCode.ENTITY_NOT_FOUND, "账号不存在");
        Zssert.check(account.getStatus() == EnableEnum.ENABLE, ResultCode.INVALID_PARAMS, "账号已停用");

        Zssert.isTrue(fanSyncRateLimiter == null || fanSyncRateLimiter.tryAcquire(account.getId()),
                ResultCode.OPERATE_TOO_FREQUENTLY, "账号粉丝同步调用过于频繁");

        PlatformAdapter adapter = adapterRegistry.getAdapter(account.getPlatform());
        Zssert.isTrue(adapter.supported(), ResultCode.INVALID_PARAMS,
                "平台[" + account.getPlatform() + "]粉丝同步尚未接入");
        long start = System.currentTimeMillis();
        ApiLog.Status status = ApiLog.Status.SUCCESS;
        String error = null;
        try {
            PlatformAdapter.FanPageDTO page = adapter.fetchFans(account, PlatformAdapter.FanQuery.builder()
                    .cursor(req.getCursor())
                    .size(req.getSize())
                    .build());
            List<PlatformAdapter.FanDTO> fans = page == null || page.getFans() == null
                    ? List.of() : page.getFans();
            int inserted = insertNewFans(account, req.getOperator(), fans);
            return SyncFansDTO.builder()
                    .accountId(account.getId())
                    .platform(account.getPlatform())
                    .fetched(fans.size())
                    .inserted(inserted)
                    .nextCursor(page == null ? null : page.getNextCursor())
                    .hasMore(page != null && Boolean.TRUE.equals(page.getHasMore()))
                    .build();
        } catch (BusinessException e) {
            status = ApiLog.Status.FAILURE;
            error = e.getMessage();
            throw e;
        } catch (Exception e) {
            status = ApiLog.Status.FAILURE;
            error = e.getMessage();
            throw ResultCode.NETWORK_FAILURE.toException("粉丝同步失败", e);
        } finally {
            // 独立写日志，与业务写入不在同一事务，保证失败调用也留下审计记录
            apiLogService.record(ApiLogService.RecordReq.builder()
                    .platform(account.getPlatform())
                    .accountId(account.getId())
                    .api(ApiLogService.API_FETCH_FANS)
                    .requestSummary(String.format("cursor=%s,size=%s", req.getCursor(), req.getSize()))
                    .status(status)
                    .costMs((int) (System.currentTimeMillis() - start))
                    .error(error)
                    .operator(req.getOperator())
                    .build());
        }
    }

    /**
     * 平台事件入口：先做幂等判定，再把单条写入交给 {@link FanService#upsert}。
     */
    public void applyEvent(FanEventReq req) {
        Zssert.checkNonNull(req, "粉丝事件不能为空");
        Zssert.checkNonNull(req.getAccountId(), ResultCode.INVALID_PARAMS, "账号ID不能为空");
        Zssert.checkStringNotEmpty(req.getPlatformFanId(), ResultCode.INVALID_PARAMS, "平台粉丝ID不能为空");
        Zssert.checkNonNull(req.getFollowed(), ResultCode.INVALID_PARAMS, "关注状态不能为空");
        WebOperator operator = req.getOperator() == null ? WebOperator.SYS : req.getOperator();

        Account account = accountMapper.selectById(req.getAccountId());
        Zssert.checkNonNull(account, ResultCode.ENTITY_NOT_FOUND, "账号不存在");

        FanService.FanDTO exist = fanService.list(FanService.ListReq.builder()
                .accountId(account.getId())
                .platformFanId(req.getPlatformFanId())
                .limitSize(1)
                .build()).stream().findFirst().orElse(null);
        Fan.FollowStatus target = req.getFollowed()
                ? Fan.FollowStatus.FOLLOWED : Fan.FollowStatus.UNFOLLOWED;

        // 取关事件但库中无档案：幂等忽略；状态未变也不重复写
        if (exist == null && !req.getFollowed()) {
            return;
        }
        if (exist != null && exist.getStatus() == target) {
            return;
        }

        Fan fan = Fan.builder()
                .id(exist == null ? null : exist.getId())
                .platform(account.getPlatform())
                .accountId(account.getId())
                .platformFanId(req.getPlatformFanId())
                .unionId(req.getUnionId())
                .nickname(req.getNickname())
                .avatarUrl(req.getAvatarUrl())
                .followTime(exist == null ? LocalDateTime.now() : exist.getFollowTime())
                .status(target)
                .build();
        fanService.upsert(FanService.UpsertReq.builder()
                .fan(fan)
                .operator(operator)
                .build());
    }

    private int insertNewFans(Account account, WebOperator operator, List<PlatformAdapter.FanDTO> fans) {
        if (CollectionUtils.isEmpty(fans)) {
            return 0;
        }
        int inserted = 0;
        for (List<PlatformAdapter.FanDTO> batch : Lists.partition(fans, BATCH_SIZE)) {
            Set<String> ids = batch.stream()
                    .map(PlatformAdapter.FanDTO::getPlatformFanId)
                    .filter(StringUtils::isNotBlank)
                    .collect(Collectors.toSet());
            if (ids.isEmpty()) {
                continue;
            }
            Set<String> exists = fanService.list(FanService.ListReq.builder()
                            .accountId(account.getId())
                            .platformFanIds(ids)
                            .limitSize(ids.size())
                            .build())
                    .stream().map(Fan::getPlatformFanId).collect(Collectors.toSet());

            List<Fan> news = batch.stream()
                    .<Fan>map(d -> Fan.builder()
                            .platform(account.getPlatform())
                            .accountId(account.getId())
                            .platformFanId(d.getPlatformFanId())
                            .unionId(d.getUnionId())
                            .nickname(d.getNickname())
                            .avatarUrl(d.getAvatarUrl())
                            .followTime(d.getFollowTime())
                            .status(Fan.FollowStatus.FOLLOWED)
                            .ext(d.getExt())
                            .build())
                    .filter(f -> StringUtils.isNotBlank(f.getPlatformFanId())
                            && !exists.contains(f.getPlatformFanId()))
                    .toList();
            if (news.isEmpty()) {
                continue;
            }
            FanService.BatchUpsertDTO result = fanService.upsertBatch(FanService.BatchUpsertReq.builder()
                    .fans(news)
                    .operator(operator)
                    .build());
            inserted += result.getInserted() == null ? 0 : result.getInserted();
        }
        return inserted;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SyncFansReq {
        Long accountId;
        /** 平台游标；首页传空 */
        String cursor;
        /** 单次拉取条数 */
        Integer size;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SyncFansDTO {
        Long accountId;
        Account.Platform platform;
        Integer fetched;
        /** 本页实际新增落库条数 */
        Integer inserted;
        String nextCursor;
        Boolean hasMore;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FanEventReq {
        Long accountId;
        String platformFanId;
        String unionId;
        String nickname;
        String avatarUrl;
        /** true=关注，false=取消关注 */
        Boolean followed;
        /** 系统事件用 WebOperator.SYS */
        WebOperator operator;
    }
}
