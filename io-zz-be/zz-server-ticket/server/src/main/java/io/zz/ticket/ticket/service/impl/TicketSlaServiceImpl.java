package io.zz.ticket.ticket.service.impl;

import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ticket.ticket.dao.TicketSlaMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSla;
import io.zz.ticket.ticket.entity.TicketSlaConfig;
import io.zz.ticket.ticket.service.TicketSlaConfigService;
import io.zz.ticket.ticket.service.TicketSlaService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Service
@RequiredArgsConstructor
public class TicketSlaServiceImpl extends ServiceImpl<TicketSlaMapper, TicketSla> implements TicketSlaService {

    private final TicketSlaConfigService ticketSlaConfigService;

    @Override
    public TicketSla init(Ticket ticket) {
        TicketSlaConfig config = ticketSlaConfigService.match(ticket.getCategoryId(), ticket.getPriority());
        if (config == null) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now();
        return TicketSla.builder()
                .ticketId(ticket.getId())
                .configId(config.getId())
                .level(TicketSla.Level.NORMAL)
                .responseMinutes(config.getResponseMinutes())
                .resolveMinutes(config.getResolveMinutes())
                .warnPercent(config.getWarnPercent())
                .escalatePercent(config.getEscalatePercent())
                .startTime(now)
                .respondDeadline(now.plusMinutes(config.getResponseMinutes()))
                .resolveDeadline(now.plusMinutes(config.getResolveMinutes()))
                .pausedMillis(0L)
                .build();
    }

    @Override
    public TicketSla getByTicketId(Long ticketId) {
        if (ticketId == null) {
            return null;
        }
        return lambdaQuery().eq(TicketSla::getTicketId, ticketId).last("limit 1").one();
    }

    @Override
    public List<TicketSla> listByTicketIds(Collection<Long> ticketIds) {
        if (CollectionUtils.isEmpty(ticketIds)) {
            return List.of();
        }
        return lambdaQuery().in(TicketSla::getTicketId, ticketIds).list();
    }

    @Override
    public void saveSla(TicketSla sla) {
        save(sla);
    }

    @Override
    public void updateSla(TicketSla sla) {
        updateById(sla);
    }

    @Override
    public void onRespond(TicketSla sla) {
        if (sla == null || sla.getRespondTime() != null) {
            return;
        }
        sla.setRespondTime(LocalDateTime.now());
    }

    @Override
    public void onPause(TicketSla sla) {
        if (sla == null || sla.getPausedAt() != null) {
            return;
        }
        sla.setPausedAt(LocalDateTime.now());
    }

    @Override
    public void onResume(TicketSla sla) {
        if (sla == null || sla.getPausedAt() == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        long pausedMillis = Math.max(0, Duration.between(sla.getPausedAt(), now).toMillis());
        Duration paused = Duration.ofMillis(pausedMillis);
        if (sla.getRespondTime() == null && sla.getRespondDeadline() != null) {
            sla.setRespondDeadline(sla.getRespondDeadline().plus(paused));
        }
        if (sla.getResolveTime() == null && sla.getResolveDeadline() != null) {
            sla.setResolveDeadline(sla.getResolveDeadline().plus(paused));
        }
        sla.setPausedMillis((sla.getPausedMillis() == null ? 0L : sla.getPausedMillis()) + pausedMillis);
        sla.setPausedAt(null);
    }

    @Override
    public void onResolve(TicketSla sla) {
        if (sla == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        if (sla.getRespondTime() == null) {
            sla.setRespondTime(now);
        }
        if (sla.getResolveTime() != null) {
            return;
        }
        sla.setResolveTime(now);
        boolean met = sla.getResolveDeadline() == null || !now.isAfter(sla.getResolveDeadline());
        sla.setLevel(met ? TicketSla.Level.MET : TicketSla.Level.MISSED);
    }

    @Override
    public LevelChange evaluate(Ticket ticket, TicketSla sla) {
        if (sla == null || ticket == null) {
            return null;
        }
        if (sla.getLevel() == TicketSla.Level.MET || sla.getLevel() == TicketSla.Level.MISSED) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now();
        TicketSla.Level worst = TicketSla.Level.NORMAL;
        LocalDateTime worstDeadline = null;

        if (sla.getRespondTime() == null && sla.getRespondDeadline() != null) {
            TicketSla.Level level = levelAt(now, sla.getRespondDeadline(),
                    sla.getResponseMinutes(), sla.getWarnPercent(), sla.getEscalatePercent());
            if (severity(level) > severity(worst)) {
                worst = level;
                worstDeadline = sla.getRespondDeadline();
            }
        }
        if (sla.getResolveTime() == null && sla.getResolveDeadline() != null) {
            TicketSla.Level level = levelAt(now, sla.getResolveDeadline(),
                    sla.getResolveMinutes(), sla.getWarnPercent(), sla.getEscalatePercent());
            if (severity(level) > severity(worst)
                    || (level == worst && (worstDeadline == null || sla.getResolveDeadline().isBefore(worstDeadline)))) {
                worst = level;
                worstDeadline = sla.getResolveDeadline();
            }
        }

        TicketSla.Level oldLevel = sla.getLevel() == null ? TicketSla.Level.NORMAL : sla.getLevel();
        if (worst == oldLevel) {
            return null;
        }
        return new LevelChange()
                .ticketId(ticket.getId())
                .ticketCode(ticket.getCode())
                .oldLevel(oldLevel)
                .newLevel(worst)
                .deadline(worstDeadline)
                .assigneeId(ticket.getAssigneeId())
                .assigneeName(ticket.getAssigneeName())
                .handleWorkGroupId(ticket.getHandleWorkGroupId());
    }

    private TicketSla.Level levelAt(LocalDateTime now, LocalDateTime deadline, Integer windowMinutes,
                                    Integer warnPercent, Integer escalatePercent) {
        if (deadline == null) {
            return TicketSla.Level.NORMAL;
        }
        if (!now.isBefore(deadline)) {
            return TicketSla.Level.BREACH;
        }
        if (windowMinutes == null || windowMinutes <= 0
                || warnPercent == null || escalatePercent == null) {
            return TicketSla.Level.NORMAL;
        }
        LocalDateTime warnAt = deadline.minusMinutes((long) windowMinutes * (100 - warnPercent) / 100);
        LocalDateTime escalateAt = deadline.minusMinutes((long) windowMinutes * (100 - escalatePercent) / 100);
        if (!now.isBefore(escalateAt)) {
            return TicketSla.Level.URGENT;
        }
        if (!now.isBefore(warnAt)) {
            return TicketSla.Level.WARN;
        }
        return TicketSla.Level.NORMAL;
    }

    private int severity(TicketSla.Level level) {
        return switch (level) {
            case WARN -> 1;
            case URGENT -> 2;
            case BREACH -> 3;
            default -> 0;
        };
    }
}
