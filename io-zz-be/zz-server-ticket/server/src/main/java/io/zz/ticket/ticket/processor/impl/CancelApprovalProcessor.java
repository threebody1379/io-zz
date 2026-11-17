package io.zz.ticket.ticket.processor.impl;

import io.zz.flow.api.FlowInstanceApi;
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

/**
 * 撤销审批（工单动作）：取消 flow 实例 → 恢复 SLA 计时 → 工单恢复 PROCESSING 并清空流程挂接。
 * 本动作没有额外参数，工单由入口按 id 预加载。
 */
@Component
public class CancelApprovalProcessor extends AbstractTicketProcessor {

    private final FlowInstanceApi flowInstanceApi;

    public CancelApprovalProcessor(TicketService ticketService,
                                   TicketMapper ticketMapper,
                                   TicketSlaService ticketSlaService,
                                   TicketTypeService ticketTypeService,
                                   TicketCategoryService ticketCategoryService,
                                   WorkGroupApi workGroupApi,
                                   EventProducer eventProducer,
                                   FlowInstanceApi flowInstanceApi) {
        super(ticketService, ticketMapper, ticketSlaService, ticketTypeService,
                ticketCategoryService, workGroupApi, eventProducer);
        this.flowInstanceApi = flowInstanceApi;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        WebOperator operator = context.getOperator();
        requireOperatorId(operator, "请先登录后再撤销审批");
        TicketService.TicketDTO ticket = context.requireTicket();
        Zssert.checkNonNull(ticket.getFlowInstanceId(), ResultCode.INVALID_PARAMS, "该工单未挂接审批流，无需撤销");

        flowInstanceApi.cancel(FlowInstanceApi.CancelReq.builder().id(ticket.getFlowInstanceId()).build());

        slaAction(ticket, operator, TicketSlaService.Action.RESUME);
        Ticket update = new Ticket();
        update.setId(ticket.getId());
        update.setFlowInstanceId(null);
        update.setFlowStatus(null);
        update.setStatus(Ticket.Status.PROCESSING);
        updateTicket(update, operator);

        return ProcessResult.success(TicketService.UpsertDTO.builder()
                .ticket(reload(ticket.getId())).build());
    }
}
