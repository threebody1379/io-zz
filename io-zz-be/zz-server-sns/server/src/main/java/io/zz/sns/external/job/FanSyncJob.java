package io.zz.sns.external.job;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.sns.external.adapter.PlatformAdapterRegistry;
import io.zz.sns.external.dao.AccountMapper;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.service.FanSyncSupport;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.mybatisplus.plugins.tenant.CrossTenantQuery;
import io.zz.support.redis.job.JobContext;
import io.zz.support.redis.job.JobResult;
import io.zz.support.redis.job.JobWatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 粉丝定时同步：分页断点续跑，单轮只处理一个账号的有限页数，跑满让出，下次从 context 继续。
 * <p>
 * 只做增量新增，不拉全量做差集：关注 / 取关由平台事件驱动（{@code FanSyncSupport#applyEvent}），
 * 因此即使账号有数百万粉丝也不会出现内存爆炸或分页误判取关。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FanSyncJob {

    private static final String CTX_ACCOUNT_ID = "accountId";
    private static final String CTX_CURSOR = "cursor";
    private static final String CTX_PAGES = "pages";
    private static final String CTX_LAST_ACCOUNT_ID = "lastAccountId";

    /** 单轮单账号最多拉取页数，避免长事务与长时间占用 */
    private static final int MAX_PAGES_PER_RUN = 500;
    private static final int PAGE_SIZE = 1000;

    private final AccountMapper accountMapper;
    private final PlatformAdapterRegistry adapterRegistry;
    private final FanSyncSupport fanSyncSupport;

    @JobWatcher(name = "sns-fan-sync", fixedDelay = 300, initialDelay = 60,
            lockWaitTime = 5, lockLeaseTime = 600, timeUnit = TimeUnit.SECONDS)
    public JobResult sync(JobContext jobContext) {
        Map<String, Object> ctx = jobContext.getContext() == null
                ? new HashMap<>() : new HashMap<>(jobContext.getContext());
        int pages = number(ctx.get(CTX_PAGES));
        Long accountId = nullableLong(ctx.get(CTX_ACCOUNT_ID));
        String cursor = (String) ctx.get(CTX_CURSOR);
        Long lastAccountId = nullableLong(ctx.get(CTX_LAST_ACCOUNT_ID));

        if (accountId == null) {
            accountId = nextAccountId(lastAccountId);
            // 轮到末尾后从头开始，避免任务空转
            if (accountId == null && lastAccountId != null) {
                accountId = nextAccountId(0L);
            }
            if (accountId == null) {
                return JobResult.builder().status(JobLogVO.Status.SUCCESS)
                        .results(Map.of("skipped", 1)).context(ctx).build();
            }
            ctx.put(CTX_ACCOUNT_ID, accountId);
            ctx.put(CTX_PAGES, 0);
            pages = 0;
        }

        int inserted = 0;
        try {
            final Long currentAccountId = accountId;
            Account account = CrossTenantQuery.call(() -> accountMapper.selectById(currentAccountId));
            if (account == null || account.getStatus() != EnableEnum.ENABLE) {
                finishAccount(ctx, accountId);
                return JobResult.builder().status(JobLogVO.Status.SUCCESS)
                        .results(Map.of("skippedAccount", accountId)).context(ctx).build();
            }
            // 平台尚未接入：静默跳过，避免骨架阶段每轮刷 WARN 异常栈
            if (!adapterRegistry.isSupported(account.getPlatform())) {
                finishAccount(ctx, accountId);
                return JobResult.builder().status(JobLogVO.Status.SUCCESS)
                        .results(Map.of("skippedUnsupported", account.getPlatform().name()))
                        .context(ctx).build();
            }

            // 账号所属租户建立隔离上下文，fanService 内的父账号查询与粉丝写入才可见
            DataIsolationContext.init(account.getTenantId());
            FanSyncSupport.SyncFansDTO result = fanSyncSupport.syncFans(FanSyncSupport.SyncFansReq.builder()
                    .accountId(accountId)
                    .cursor(cursor)
                    .size(PAGE_SIZE)
                    .operator(WebOperator.SYS)
                    .build());
            inserted = result.getInserted() == null ? 0 : result.getInserted();
            pages++;

            if (Boolean.TRUE.equals(result.getHasMore()) && pages < MAX_PAGES_PER_RUN) {
                // 未跑完：保留账号与游标，下次继续（批次号无需落库，断点在 job_log.context）
                ctx.put(CTX_CURSOR, result.getNextCursor());
                ctx.put(CTX_PAGES, pages);
            } else {
                finishAccount(ctx, accountId);
            }
        } catch (Exception e) {
            log.warn("[sns] 账号 {} 粉丝同步失败，跳过本轮", accountId, e);
            // 失败不卡住断点：换下一个账号，后续轮次还会重新覆盖
            finishAccount(ctx, accountId);
        } finally {
            DataIsolationContext.clear();
        }

        return JobResult.builder()
                .status(JobLogVO.Status.SUCCESS)
                .results(Map.of("accountId", accountId, "pages", pages, "inserted", inserted))
                .context(ctx)
                .build();
    }

    /** 单个账号本轮结束：清断点、推进 lastAccountId */
    private void finishAccount(Map<String, Object> ctx, Long accountId) {
        ctx.remove(CTX_ACCOUNT_ID);
        ctx.remove(CTX_CURSOR);
        ctx.remove(CTX_PAGES);
        ctx.put(CTX_LAST_ACCOUNT_ID, accountId);
    }

    /** 跨租户取下一批账号中的最小 id */
    private Long nextAccountId(Long afterId) {
        return CrossTenantQuery.call(() -> {
            List<Account> accounts = accountMapper.selectList(Wrappers.<Account>lambdaQuery()
                    .select(Account::getId)
                    .eq(Account::getStatus, EnableEnum.ENABLE)
                    .gt(Account::getId, afterId == null ? 0L : afterId)
                    .orderByAsc(Account::getId)
                    .last("limit 1"));
            return accounts.isEmpty() ? null : accounts.get(0).getId();
        });
    }

    private static int number(Object value) {
        return value instanceof Number n ? n.intValue() : 0;
    }

    private static Long nullableLong(Object value) {
        return value instanceof Number n ? n.longValue() : null;
    }
}
