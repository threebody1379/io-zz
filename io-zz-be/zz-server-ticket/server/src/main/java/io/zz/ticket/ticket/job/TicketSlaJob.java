package io.zz.ticket.ticket.job;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.dao.mybatisplus.plugins.tenant.CrossTenantQuery;
import io.zz.support.event.producer.EventProducer;
import io.zz.support.redis.job.JobResult;
import io.zz.support.redis.job.JobWatcher;
import io.zz.ticket.ticket.dao.TicketMapper;
import io.zz.ticket.ticket.dao.TicketSlaMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSla;
import io.zz.ticket.ticket.event.inner.TicketSlaEventCode;
import io.zz.ticket.ticket.event.inner.payload.TicketSlaLevelChangedPayload;
import io.zz.ticket.ticket.service.TicketSlaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * SLA 定时扫描：时间驱动而非状态驱动，引擎不会在到点那一刻发事件，必须由任务轮询。
 * <p>
 * 判定所需的等级与截止时间都在 {@code ticket_sla}，因此两段查询：先按档案筛候选（带 limit），
 * 再按 id 批量取工单并剔除终态，等价于 join 但不需要自定义 SQL / XML。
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
    private final TicketSlaMapper ticketSlaMapper;
    private final TicketSlaService ticketSlaService;
    private final EventProducer eventProducer;

    @JobWatcher(name = "ticket-sla", fixedDelay = 60, initialDelay = 60,
            lockWaitTime = 1, lockLeaseTime = 300, timeUnit = TimeUnit.SECONDS)
    public JobResult scan() {
        List<Long> tenantIds = CrossTenantQuery.call(() -> ticketSlaMapper.selectList(
                        new QueryWrapper<TicketSla>()
                                .select("DISTINCT tenant_id")
                                .isNotNull("tenant_id"))
                .stream()
                .map(TicketSla::getTenantId)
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
        // 等级未终态且仍有未完成截止时间的档案才需要判定；按解决截止升序，优先处理最先到期的工单
        List<TicketSla> slas = ticketSlaMapper.selectList(new QueryWrapper<TicketSla>()
                .and(w -> w.in("level", TicketSla.Level.NORMAL.name(), TicketSla.Level.WARN.name(),
                                TicketSla.Level.URGENT.name(), TicketSla.Level.BREACH.name())
                        .or().isNull("level"))
                .and(w -> w.isNotNull("respond_deadline").or().isNotNull("resolve_deadline"))
                .orderByAsc("resolve_deadline")
                .last("limit " + BATCH_SIZE));
        if (slas.isEmpty()) {
            return new TenantStat(0, 0, 0);
        }

        Set<Long> ticketIds = slas.stream().map(TicketSla::getTicketId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (ticketIds.isEmpty()) {
            return new TenantStat(slas.size(), 0, 0);
        }
        List<Ticket> tickets = ticketMapper.selectList(new QueryWrapper<Ticket>()
                .in("id", ticketIds)
                .notIn("status", Ticket.Status.RESOLVED.name(), Ticket.Status.CLOSED.name()));
        Map<Long, Ticket> ticketMap = tickets.stream()
                .collect(Collectors.toMap(Ticket::getId, Function.identity(), (left, right) -> left));

        int changed = 0;
        int failed = 0;
        for (TicketSla sla : slas) {
            Ticket ticket = ticketMap.get(sla.getTicketId());
            // 工单已终态或已删除：档案保留用于统计，但不再判定等级
            if (ticket == null) {
                continue;
            }
            try {
                TicketSlaService.LevelChange change = ticketSlaService.evaluate(ticket, sla);
                if (change == null) {
                    continue;
                }
                TicketSla update = new TicketSla();
                update.setId(sla.getId());
                update.setLevel(change.getNewLevel());
                ticketSlaMapper.updateById(update);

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
                log.warn("[ticket] 工单 {} SLA 等级判定失败", sla.getTicketId(), e);
            }
        }
        return new TenantStat(slas.size(), changed, failed);
    }

    private record TenantStat(int candidates, int changed, int failed) {
    }
}
