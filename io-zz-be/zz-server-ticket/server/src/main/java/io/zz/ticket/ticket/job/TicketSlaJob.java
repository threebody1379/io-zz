package io.zz.ticket.ticket.job;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.dao.mybatisplus.plugins.tenant.CrossTenantQuery;
import io.zz.support.event.producer.EventProducer;
import io.zz.support.redis.job.JobResult;
import io.zz.support.redis.job.JobWatcher;
import io.zz.ticket.ticket.dao.TicketMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.event.inner.TicketSlaEventCode;
import io.zz.ticket.ticket.event.inner.payload.TicketSlaLevelChangedPayload;
import io.zz.ticket.ticket.service.TicketSlaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * SLA 定时扫描：时间驱动而非状态驱动，引擎不会在到点那一刻发事件，必须由任务轮询。
 * <p>
 * 只判定等级变化并发事件；通知/升级交给 {@code TicketSlaHandler}，避免任务里做跨服务调用。
 * 等级相同不重复发事件，天然幂等。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TicketSlaJob {

    /** 单租户单轮扫描上限 */
    private static final int BATCH_SIZE = 500;

    private final TicketMapper ticketMapper;
    private final TicketSlaService ticketSlaService;
    private final EventProducer eventProducer;

    @JobWatcher(name = "ticket-sla", fixedDelay = 60, initialDelay = 60,
            lockWaitTime = 1, lockLeaseTime = 300, timeUnit = TimeUnit.SECONDS)
    public JobResult scan() {
        List<Long> tenantIds = CrossTenantQuery.call(() -> ticketMapper.selectList(
                        new QueryWrapper<Ticket>()
                                .select("DISTINCT tenant_id")
                                .isNotNull("tenant_id"))
                .stream()
                .map(Ticket::getTenantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList());

        int candidates = 0;
        int changed = 0;
        int failed = 0;
        for (Long tenantId : tenantIds) {
            try {
                DataIsolationContext.init(tenantId);
                TenantStat stat = scanTenant();
                candidates += stat.candidates();
                changed += stat.changed();
                failed += stat.failed();
            } catch (Exception e) {
                failed++;
                log.warn("[ticket] 租户 {} SLA 扫描失败", tenantId, e);
            } finally {
                DataIsolationContext.clear();
            }
        }
        return JobResult.builder()
                .status(JobLogVO.Status.SUCCESS)
                .results(Map.of("candidates", candidates, "changed", changed, "failed", failed))
                .build();
    }

    private TenantStat scanTenant() {
        QueryWrapper<Ticket> query = new QueryWrapper<Ticket>()
                .notIn("status", Ticket.Status.RESOLVED.name(), Ticket.Status.CLOSED.name())
                .and(w -> w.in("sla_level", Ticket.SlaLevel.NORMAL.name(), Ticket.SlaLevel.WARN.name(),
                                Ticket.SlaLevel.URGENT.name(), Ticket.SlaLevel.BREACH.name())
                        .or().isNull("sla_level"))
                .and(w -> w.isNotNull("respond_deadline").or().isNotNull("resolve_deadline"))
                .last("limit " + BATCH_SIZE);
        List<Ticket> tickets = ticketMapper.selectList(query);

        int changed = 0;
        int failed = 0;
        for (Ticket ticket : tickets) {
            try {
                TicketSlaService.LevelChange change = ticketSlaService.evaluate(ticket);
                if (change == null) {
                    continue;
                }
                Ticket update = new Ticket();
                update.setId(ticket.getId());
                update.setSlaLevel(change.getNewLevel());
                ticketMapper.updateById(update);

                eventProducer.send(TicketSlaEventCode.TICKET_SLA_LEVEL_CHANGED,
                        TicketSlaLevelChangedPayload.builder()
                                .ticketId(change.getTicketId())
                                .ticketCode(change.getTicketCode())
                                .oldLevel(change.getOldLevel())
                                .newLevel(change.getNewLevel())
                                .deadline(change.getDeadline())
                                .assigneeId(change.getAssigneeId())
                                .assigneeName(change.getAssigneeName())
                                .handleWorkGroupId(change.getHandleWorkGroupId())
                                .build());
                changed++;
            } catch (Exception e) {
                failed++;
                log.warn("[ticket] 工单 {} SLA 等级判定失败", ticket.getId(), e);
            }
        }
        return new TenantStat(tickets.size(), changed, failed);
    }

    private record TenantStat(int candidates, int changed, int failed) {
    }
}
