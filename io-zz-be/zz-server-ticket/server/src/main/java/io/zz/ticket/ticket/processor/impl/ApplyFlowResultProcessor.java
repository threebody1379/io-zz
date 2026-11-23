package io.zz.ticket.ticket.processor.impl;

import io.zz.flow.api.WorkGroupApi;
import io.zz.ticket.ticket.dao.TicketMapper;
import io.zz.ticket.ticket.processor.AbstractTicketProcessor;
import io.zz.ticket.ticket.processor.TicketPersonResolver;
import io.zz.ticket.ticket.service.TicketCategoryService;
import io.zz.ticket.ticket.service.TicketService;
import io.zz.ticket.ticket.service.TicketSlaService;
import io.zz.ticket.ticket.service.TicketTypeService;
import lombok.Data;
import org.springframework.stereotype.Component;

/**
 * 回写审批结果（工单动作）：由 flow 终态事件或手动同步触发，按流程实例ID反查工单，
 * 将 APPROVED / REJECTED / CANCELLED 映射回工单状态并同步 SLA 计时。
 * <p>
 * 工单由参数中的 flowInstanceId 定位（非工单 id），因此入口不预加载工单；操作人固定为系统。
 */
@Component
public class ApplyFlowResultProcessor extends AbstractTicketProcessor {

    public ApplyFlowResultProcessor(TicketService ticketService,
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
        Param param = context.params(Param.class);
        applyFlowResult(param.getInstanceId(), param.getFlowStatus(), context.getOperator());
        return ProcessResult.success(null);
    }

    @Data
    public static class Param {
        /** flow 流程实例ID（对应 ticket.flow_instance_id） */
        private Long instanceId;
        /** flow 终态：APPROVED / REJECTED / CANCELLED */
        private String flowStatus;
    }
}
