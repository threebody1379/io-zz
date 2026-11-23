package io.zz.ticket.ticket.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.ticket.ticket.dao.TicketSlaMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSla;
import io.zz.ticket.ticket.entity.TicketSlaConfig;
import io.zz.ticket.ticket.service.TicketSlaConfigService;
import io.zz.ticket.ticket.service.TicketSlaService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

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
    public List<TicketSla> list(ListReq req) {
        QueryWrapper<TicketSla> wrapper = req.toQueryWrapper()
                .last("limit " + (req.getLimitSize() == null ? 200 : req.getLimitSize()));
        return list(wrapper);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Zssert.checkNonNull(req, "更新请求不能为空");
        TicketSla sla = req.getSla();
        Zssert.checkNonNull(sla, "SLA档案不能为空");
        WebOperator operator = Optional.ofNullable(req.getOperator()).orElse(WebOperator.SYS);

        if (!CollectionUtils.isEmpty(req.getActions())) {
            for (Action action : req.getActions()) {
                applyAction(sla, action);
            }
        }

        boolean changed;
        if (sla.getId() == null) {
            fillAudit(sla, operator, true);
            changed = save(sla);
        } else if (req.getPatch() != null) {
            // 带 CAS 条件 / 显式置空的局部更新：patch 只声明 set 与附加条件，id 与修改人由服务补齐
            LambdaUpdateWrapper<TicketSla> wrapper = Wrappers.<TicketSla>lambdaUpdate()
                    .eq(TicketSla::getId, sla.getId());
            req.getPatch().accept(wrapper);
            wrapper.set(TicketSla::getModifier, operator.getOperatorName())
                    .set(TicketSla::getModifierId, operator.getOperatorId());
            changed = update(wrapper);
        } else {
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(sla, "id");
            fillAudit(sla, operator, false);
            changed = nonNullContent && updateById(sla);
        }

        return UpsertDTO.builder()
                .sla(getById(sla.getId()))
                .changed(changed)
                .build();
    }

    private void fillAudit(TicketSla sla, WebOperator operator, boolean create) {
        if (create) {
            sla.setCreator(operator.getOperatorName());
            sla.setCreatorId(operator.getOperatorId());
        }
        sla.setModifier(operator.getOperatorName());
        sla.setModifierId(operator.getOperatorId());
    }

    private void applyAction(TicketSla sla, Action action) {
        if (sla == null || action == null) {
            return;
        }
        switch (action) {
            case RESPOND -> onRespond(sla);
            case PAUSE -> onPause(sla);
            case RESUME -> onResume(sla);
            case RESOLVE -> onResolve(sla);
        }
    }

    private void onRespond(TicketSla sla) {
        if (sla.getRespondTime() != null) {
            return;
        }
        sla.setRespondTime(LocalDateTime.now());
    }

    private void onPause(TicketSla sla) {
        if (sla.getPausedAt() != null) {
            return;
        }
        sla.setPausedAt(LocalDateTime.now());
    }

    private void onResume(TicketSla sla) {
        if (sla.getPausedAt() == null) {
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

    private void onResolve(TicketSla sla) {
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
        // 暂停期间截止时间尚未顺延，按原截止时间判定会误升级；恢复后再继续计时
        if (sla.getPausedAt() != null) {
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
                .assigneePersonId(ticket.getAssigneePersonId())
                .assigneePersonName(ticket.getAssigneePersonName())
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
