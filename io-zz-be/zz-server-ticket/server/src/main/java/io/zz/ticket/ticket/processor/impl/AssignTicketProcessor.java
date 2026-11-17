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
import lombok.Data;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 分派 / 转派（工单动作）：指定处理人 → PROCESSING；仅派到工作组 → PENDING（待认领）。
 * <p>
 * 用 UpdateWrapper 显式 set：转派到工作组时需要把处理人置空（updateById 会忽略 null）。
 */
@Component
public class AssignTicketProcessor extends AbstractTicketProcessor {

    public AssignTicketProcessor(TicketService ticketService,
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
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        requireOperatorId(operator, "请先登录后再分派工单");
        Zssert.isTrue(param.getAssigneeId() != null || param.getHandleWorkGroupId() != null,
                ResultCode.INVALID_PARAMS, "处理人或处理工作组至少指定一个");
        TicketService.TicketDTO ticket = context.requireTicket();

        List<TicketSlaService.Action> actions = new ArrayList<>();
        if (param.getAssigneeId() != null) {
            actions.add(TicketSlaService.Action.RESPOND);
        }
        if (ticket.getStatus() == Ticket.Status.APPROVING) {
            actions.add(TicketSlaService.Action.RESUME);
        }
        slaAction(ticket, operator, actions.toArray(new TicketSlaService.Action[0]));

        updateTicket(ticket.getId(), operator, uw -> uw
                .set(Ticket::getHandleWorkGroupId, param.getHandleWorkGroupId())
                .set(Ticket::getHandleWorkGroupName, param.getHandleWorkGroupName())
                .set(Ticket::getAssigneeId, param.getAssigneeId())
                .set(Ticket::getAssigneeName, param.getAssigneeName())
                .set(Ticket::getFeature, ticket.getFeature())
                .set(Ticket::getStatus, param.getAssigneeId() != null
                        ? Ticket.Status.PROCESSING : Ticket.Status.PENDING));

        return ProcessResult.success(TicketService.UpsertDTO.builder()
                .ticket(reload(ticket.getId())).build());
    }

    @Data
    public static class Param {
        private Long assigneeId;
        private String assigneeName;
        private Long handleWorkGroupId;
        private String handleWorkGroupName;
    }
}
