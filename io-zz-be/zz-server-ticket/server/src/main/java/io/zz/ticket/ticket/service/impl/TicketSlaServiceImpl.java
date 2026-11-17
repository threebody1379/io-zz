package io.zz.ticket.ticket.service.impl;

import io.zz.support.dao.support.utils.BitMask;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSlaConfig;
import io.zz.ticket.ticket.service.TicketSlaConfigService;
import io.zz.ticket.ticket.service.TicketSlaService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;

@Service
@RequiredArgsConstructor
public class TicketSlaServiceImpl implements TicketSlaService {

    private final TicketSlaConfigService ticketSlaConfigService;

    @Override
    public void init(Ticket ticket) {
        TicketSlaConfig config = ticketSlaConfigService.match(ticket.getCategoryId(), ticket.getPriority());
        if (config == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        ticket.setSlaConfigId(config.getId());
        ticket.setSlaResponseMinutes(config.getResponseMinutes());
        ticket.setSlaResolveMinutes(config.getResolveMinutes());
        ticket.setSlaWarnPercent(config.getWarnPercent());
        ticket.setSlaEscalatePercent(config.getEscalatePercent());
        ticket.setSlaLevel(Ticket.SlaLevel.NORMAL);
        ticket.setRespondDeadline(now.plusMinutes(config.getResponseMinutes()));
        ticket.setResolveDeadline(now.plusMinutes(config.getResolveMinutes()));
        ticket.setRespondTime(null);
        ticket.setResolveTime(null);
        ticket.setSlaPausedAt(null);
        ticket.setSlaPausedMillis(0L);
    }

    @Override
    public void onRespond(Ticket ticket) {
        if (ticket.getRespondTime() == null) {
            ticket.setRespondTime(LocalDateTime.now());
        }
    }

    @Override
    public void onPause(Ticket ticket) {
        if (isPaused(ticket)) {
            return;
        }
        ticket.setSlaPausedAt(LocalDateTime.now());
        ticket.setFeature(BitMask.enableBits(ticket.getFeature(), Ticket.Feature.SLA_PAUSED));
    }

    @Override
    public void onResume(Ticket ticket) {
        if (!isPaused(ticket) || ticket.getSlaPausedAt() == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        long pausedMillis = Math.max(0, Duration.between(ticket.getSlaPausedAt(), now).toMillis());
        Duration paused = Duration.ofMillis(pausedMillis);
        if (ticket.getRespondTime() == null && ticket.getRespondDeadline() != null) {
            ticket.setRespondDeadline(ticket.getRespondDeadline().plus(paused));
        }
        if (ticket.getResolveTime() == null && ticket.getResolveDeadline() != null) {
            ticket.setResolveDeadline(ticket.getResolveDeadline().plus(paused));
        }
        ticket.setSlaPausedMillis((ticket.getSlaPausedMillis() == null ? 0L : ticket.getSlaPausedMillis()) + pausedMillis);
        ticket.setSlaPausedAt(null);
        ticket.setFeature(BitMask.disableBits(ticket.getFeature(), Ticket.Feature.SLA_PAUSED));
    }

    @Override
    public void onResolve(Ticket ticket) {
        LocalDateTime now = LocalDateTime.now();
        if (ticket.getRespondTime() == null) {
            ticket.setRespondTime(now);
        }
        if (ticket.getResolveTime() != null) {
            return;
        }
        ticket.setResolveTime(now);
        boolean met = ticket.getResolveDeadline() == null || !now.isAfter(ticket.getResolveDeadline());
        ticket.setSlaLevel(met ? Ticket.SlaLevel.MET : Ticket.SlaLevel.MISSED);
    }

    @Override
    public LevelChange evaluate(Ticket ticket) {
        if (ticket.getSlaLevel() == Ticket.SlaLevel.MET
                || ticket.getSlaLevel() == Ticket.SlaLevel.MISSED) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now();
        Ticket.SlaLevel worst = Ticket.SlaLevel.NORMAL;
        LocalDateTime worstDeadline = null;

        if (ticket.getRespondTime() == null && ticket.getRespondDeadline() != null) {
            Ticket.SlaLevel level = levelAt(now, ticket.getRespondDeadline(),
                    ticket.getSlaResponseMinutes(), ticket.getSlaWarnPercent(), ticket.getSlaEscalatePercent());
            if (severity(level) > severity(worst)) {
                worst = level;
                worstDeadline = ticket.getRespondDeadline();
            }
        }
        if (ticket.getResolveTime() == null && ticket.getResolveDeadline() != null) {
            Ticket.SlaLevel level = levelAt(now, ticket.getResolveDeadline(),
                    ticket.getSlaResolveMinutes(), ticket.getSlaWarnPercent(), ticket.getSlaEscalatePercent());
            if (severity(level) > severity(worst)
                    || (level == worst && (worstDeadline == null || ticket.getResolveDeadline().isBefore(worstDeadline)))) {
                worst = level;
                worstDeadline = ticket.getResolveDeadline();
            }
        }

        Ticket.SlaLevel oldLevel = ticket.getSlaLevel() == null ? Ticket.SlaLevel.NORMAL : ticket.getSlaLevel();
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

    private boolean isPaused(Ticket ticket) {
        return Ticket.Feature.SLA_PAUSED.isEnabled(ticket.getFeature());
    }

    private Ticket.SlaLevel levelAt(LocalDateTime now, LocalDateTime deadline, Integer windowMinutes,
                                    Integer warnPercent, Integer escalatePercent) {
        if (deadline == null) {
            return Ticket.SlaLevel.NORMAL;
        }
        if (!now.isBefore(deadline)) {
            return Ticket.SlaLevel.BREACH;
        }
        if (windowMinutes == null || windowMinutes <= 0
                || warnPercent == null || escalatePercent == null) {
            return Ticket.SlaLevel.NORMAL;
        }
        LocalDateTime warnAt = deadline.minusMinutes((long) windowMinutes * (100 - warnPercent) / 100);
        LocalDateTime escalateAt = deadline.minusMinutes((long) windowMinutes * (100 - escalatePercent) / 100);
        if (!now.isBefore(escalateAt)) {
            return Ticket.SlaLevel.URGENT;
        }
        if (!now.isBefore(warnAt)) {
            return Ticket.SlaLevel.WARN;
        }
        return Ticket.SlaLevel.NORMAL;
    }

    private int severity(Ticket.SlaLevel level) {
        return switch (level) {
            case WARN -> 1;
            case URGENT -> 2;
            case BREACH -> 3;
            default -> 0;
        };
    }
}
