package io.zz.ticket.ticket.processor.impl;

import io.zz.flow.api.WorkGroupApi;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.ticket.ticket.dao.TicketMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.processor.AbstractTicketProcessor;
import io.zz.ticket.ticket.service.TicketCategoryService;
import io.zz.ticket.ticket.service.TicketService;
import io.zz.ticket.ticket.service.TicketSlaService;
import io.zz.ticket.ticket.service.TicketTypeService;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * 认领工单（工单动作）：工单派到工作组后由该组成员认领，回填处理人、置 PROCESSING 并记响应时间。
 * <p>
 * 组成员通过 flow 的 WorkGroupApi 校验，仅启用组成员可认领；flow 不可用 / 非成员一律拒绝，不降级放行。
 */
@Component
public class ClaimTicketProcessor extends AbstractTicketProcessor {

    public ClaimTicketProcessor(TicketService ticketService,
                                TicketMapper ticketMapper,
                                TicketSlaService ticketSlaService,
                                TicketTypeService ticketTypeService,
                                TicketCategoryService ticketCategoryService,
                                WorkGroupApi workGroupApi,
                                EventProducer eventProducer) {
        super(ticketService, ticketMapper, ticketSlaService, ticketTypeService,
                ticketCategoryService, workGroupApi, eventProducer);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        WebOperator operator = context.getOperator();
        requireOperatorId(operator, "请先登录后再认领工单");
        TicketService.TicketDTO ticket = context.requireTicket();
        requireActiveStatus(ticket, "认领");
        Zssert.isTrue(ticket.getStatus() == Ticket.Status.PENDING,
                ResultCode.INVALID_PARAMS, "仅待认领工单可认领");
        Zssert.checkNonNull(ticket.getHandleWorkGroupId(), ResultCode.INVALID_PARAMS, "该工单未分派到工作组，无法认领");
        Zssert.isTrue(ticket.getAssigneeId() == null, ResultCode.INVALID_PARAMS, "该工单已被认领或已指派处理人");

        List<Long> memberUserIds = workGroupApi.memberUserIds(WorkGroupApi.MemberUserIdsReq.builder()
                .groupIds(Set.of(ticket.getHandleWorkGroupId()))
                .build());
        Zssert.isTrue(memberUserIds != null && memberUserIds.contains(operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "您不属于该工作组或工作组已禁用，无法认领");

        slaAction(ticket, operator, TicketSlaService.Action.RESPOND);
        updateTicket(ticket.getId(), operator, uw -> uw
                .set(Ticket::getAssigneeId, operator.getOperatorId())
                .set(Ticket::getAssigneeName, operator.getOperatorName())
                .set(Ticket::getStatus, Ticket.Status.PROCESSING));

        return ProcessResult.success(TicketService.UpsertDTO.builder()
                .ticket(reload(ticket.getId())).build());
    }
}
