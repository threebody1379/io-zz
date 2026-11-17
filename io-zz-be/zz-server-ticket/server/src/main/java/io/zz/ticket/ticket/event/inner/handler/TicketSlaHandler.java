package io.zz.ticket.ticket.event.inner.handler;

import io.zz.flow.api.WorkGroupApi;
import io.zz.infra.mcs.api.McsMsgApi;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.ticket.ticket.entity.TicketSla;
import io.zz.ticket.ticket.event.inner.TicketSlaEventCode;
import io.zz.ticket.ticket.event.inner.payload.TicketSlaConfigUpsertedPayload;
import io.zz.ticket.ticket.event.inner.payload.TicketSlaLevelChangedPayload;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * SLA 事件消费：配置变更留痕；等级变更按阈值通知处理人并升级到工作组。
 * 消费逻辑必须幂等（MQ 可能重复投递）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TicketSlaHandler {

    private final EventConsumer eventConsumer;
    private final McsMsgApi mcsMsgApi;
    private final WorkGroupApi workGroupApi;

    public void onConfigUpserted(Event event, EventConsumer.Context context) {
        TicketSlaConfigUpsertedPayload payload = event.normalize(TicketSlaConfigUpsertedPayload.class);
        log.info("ticket sla config upserted: {}", payload);
    }

    public void onLevelChanged(Event event, EventConsumer.Context context) {
        TicketSlaLevelChangedPayload payload = event.normalize(TicketSlaLevelChangedPayload.class);
        if (payload.getTicketId() == null || payload.getNewLevel() == null) {
            return;
        }
        String ruleCode = switch (payload.getNewLevel()) {
            case WARN -> "TICKET_SLA_WARN";
            case URGENT -> "TICKET_SLA_ESCALATE";
            case BREACH -> "TICKET_SLA_BREACH";
            default -> null;
        };
        if (ruleCode == null) {
            return;
        }

        Set<Long> userIds = new LinkedHashSet<>();
        if (payload.getAssigneeId() != null) {
            userIds.add(payload.getAssigneeId());
        }
        if ((payload.getNewLevel() == TicketSla.Level.URGENT
                || payload.getNewLevel() == TicketSla.Level.BREACH)
                && payload.getHandleWorkGroupId() != null) {
            try {
                List<Long> members = workGroupApi.memberUserIds(WorkGroupApi.MemberUserIdsReq.builder()
                        .groupIds(Set.of(payload.getHandleWorkGroupId()))
                        .build());
                if (members != null) {
                    userIds.addAll(members);
                }
            } catch (RuntimeException e) {
                log.warn("[ticket] SLA升级查询工作组 {} 成员失败，仅通知处理人", payload.getHandleWorkGroupId(), e);
            }
        }

        Map<String, Object> params = Map.of(
                "ticketId", payload.getTicketId(),
                "ticketCode", payload.getTicketCode() == null ? "" : payload.getTicketCode(),
                "level", payload.getNewLevel().name(),
                "deadline", payload.getDeadline() == null ? "" : payload.getDeadline().toString());

        for (Long userId : userIds) {
            try {
                mcsMsgApi.send(McsMsgApi.SendReq.builder()
                        .ruleCode(ruleCode)
                        .userId(userId)
                        .params(params)
                        .bizType("TICKET_SLA")
                        .bizNo(String.valueOf(payload.getTicketId()))
                        .build());
            } catch (RuntimeException e) {
                log.warn("[ticket] SLA通知发送失败: ticket={}, user={}", payload.getTicketId(), userId, e);
            }
        }
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(TicketSlaEventCode.TICKET_SLA_CONFIG_UPSERTED,
                this::onConfigUpserted, "onConfigUpserted@TicketSlaHandler");
        eventConsumer.registerHandler(TicketSlaEventCode.TICKET_SLA_LEVEL_CHANGED,
                this::onLevelChanged, "onLevelChanged@TicketSlaHandler");
    }
}
