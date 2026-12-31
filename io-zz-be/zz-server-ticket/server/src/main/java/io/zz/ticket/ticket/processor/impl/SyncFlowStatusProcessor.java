package io.zz.ticket.ticket.processor.impl;

import io.zz.flow.api.FlowInstanceApi;
import io.zz.flow.api.WorkGroupApi;
import io.zz.ticket.ticket.dao.TicketMapper;
import io.zz.ticket.ticket.processor.AbstractTicketProcessor;
import io.zz.ticket.ticket.processor.TicketPersonResolver;
import io.zz.ticket.ticket.service.TicketCategoryService;
import io.zz.ticket.ticket.service.TicketService;
import io.zz.ticket.ticket.service.TicketSlaService;
import io.zz.ticket.ticket.service.TicketTypeService;
import org.springframework.stereotype.Component;

/**
 * 手动同步审批状态（工单动作）：拉取 flow 最新状态后复用
 * {@link AbstractTicketProcessor#applyFlowResult} 回写工单（LOCAL 无 MQ 时的补偿入口）。
 */
@Component
public class SyncFlowStatusProcessor extends AbstractTicketProcessor {

    public SyncFlowStatusProcessor(TicketService ticketService,
                                   TicketMapper ticketMapper,
                                   TicketSlaService ticketSlaService,
                                   TicketTypeService ticketTypeService,
                                   TicketCategoryService ticketCategoryService,
                                   WorkGroupApi workGroupApi,
                                   TicketPersonResolver personResolver) {
        super(ticketService, ticketMapper, ticketSlaService, ticketTypeService,
                ticketCategoryService, workGroupApi, personResolver);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Long ticketId = context.requireTicket().getId();

        FlowInstanceApi.InstanceResult instance = ticketService.flowProgress(ticketId);
        if (instance != null) {
            applyFlowResult(instance.getId(), instance.getStatus(), context.getOperator());
        }

        return ProcessResult.success(TicketService.UpsertDTO.builder()
                .ticket(reload(ticketId)).build());
    }
}
