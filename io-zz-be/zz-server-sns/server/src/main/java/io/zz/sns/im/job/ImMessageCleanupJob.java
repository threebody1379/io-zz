package io.zz.sns.im.job;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.sns.im.ImProperties;
import io.zz.sns.im.dao.ImMessageMapper;
import io.zz.sns.im.entity.Message;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.dao.mybatisplus.plugins.tenant.CrossTenantQuery;
import io.zz.support.redis.job.JobContext;
import io.zz.support.redis.job.JobResult;
import io.zz.support.redis.job.JobWatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 超期消息清理：Job 线程无租户上下文，显式绕过租户插件按 id 游标分批删除。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ImMessageCleanupJob {

    private static final String CTX_CURSOR = "cursor";
    private static final int BATCH_SIZE = 1000;

    private final ImMessageMapper messageMapper;
    private final ImProperties properties;

    @JobWatcher(name = "sns-im-message-cleanup", fixedDelay = 86400, initialDelay = 3600,
            lockWaitTime = 5, lockLeaseTime = 600, timeUnit = TimeUnit.SECONDS)
    public JobResult cleanup(JobContext jobContext) {
        Map<String, Object> ctx = jobContext.getContext() == null
                ? new HashMap<>() : new HashMap<>(jobContext.getContext());
        long cursor = ctx.get(CTX_CURSOR) == null ? 0L : ((Number) ctx.get(CTX_CURSOR)).longValue();
        LocalDateTime cutoff = LocalDateTime.now().minusDays(properties.getRetentionDays());

        List<Message> rows = CrossTenantQuery.call(() -> messageMapper.selectList(
                Wrappers.<Message>lambdaQuery()
                        .lt(Message::getSendTime, cutoff)
                        .gt(Message::getId, cursor)
                        .orderByAsc(Message::getId)
                        .last("limit " + BATCH_SIZE)));
        if (rows.isEmpty()) {
            // 本轮扫完将游标归零，下一轮从头按 send_time 重新判断哪些消息已超期
            ctx.put(CTX_CURSOR, 0L);
            return JobResult.builder().status(JobLogVO.Status.SUCCESS)
                    .results(Map.of("deleted", 0)).context(ctx).build();
        }

        List<Long> ids = rows.stream().map(Message::getId).toList();
        // 只清理消息本体；删除水位、已读记录和收藏/置顶快照不随任务清理
        int deleted = CrossTenantQuery.call(() -> messageMapper.deleteBatchIds(ids));
        ctx.put(CTX_CURSOR, ids.get(ids.size() - 1));
        log.info("IM message cleanup: deleted = {}, cursor = {}", deleted, ctx.get(CTX_CURSOR));
        return JobResult.builder().status(JobLogVO.Status.SUCCESS)
                .results(Map.of("deleted", deleted)).context(ctx).build();
    }
}
