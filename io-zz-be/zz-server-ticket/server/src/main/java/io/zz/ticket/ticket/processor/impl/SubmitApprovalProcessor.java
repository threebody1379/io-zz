package io.zz.ticket.ticket.processor.impl;

import io.zz.flow.api.FlowInstanceApi;
import io.zz.flow.api.FlowTemplateApi;
import io.zz.flow.api.WorkGroupApi;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.ticket.ticket.dao.TicketMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.processor.AbstractTicketProcessor;
import io.zz.ticket.ticket.processor.TicketPersonResolver;
import io.zz.ticket.ticket.service.TicketCategoryService;
import io.zz.ticket.ticket.service.TicketService;
import io.zz.ticket.ticket.service.TicketSlaService;
import io.zz.ticket.ticket.service.TicketTypeService;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 提交结单审批（工单动作）：校验 PROCESSING 且未挂流程 → 解析流程模板 → 发起 flow 实例 →
 * 工单置 APPROVING 并记录实例ID/状态 → 暂停 SLA。
 */
@Component
public class SubmitApprovalProcessor extends AbstractTicketProcessor {

    private final FlowTemplateApi flowTemplateApi;
    private final FlowInstanceApi flowInstanceApi;

    public SubmitApprovalProcessor(TicketService ticketService,
                                   TicketMapper ticketMapper,
                                   TicketSlaService ticketSlaService,
                                   TicketTypeService ticketTypeService,
                                   TicketCategoryService ticketCategoryService,
                                   WorkGroupApi workGroupApi,
                                   TicketPersonResolver personResolver,
                                   FlowTemplateApi flowTemplateApi,
                                   FlowInstanceApi flowInstanceApi) {
        super(ticketService, ticketMapper, ticketSlaService, ticketTypeService,
                ticketCategoryService, workGroupApi, personResolver);
        this.flowTemplateApi = flowTemplateApi;
        this.flowInstanceApi = flowInstanceApi;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        requirePersonId(operator, "请先登录后再提交审批");
        TicketService.TicketDTO ticket = context.requireTicket();
        Zssert.isTrue(ticket.getStatus() == Ticket.Status.PROCESSING,
                ResultCode.INVALID_PARAMS, "仅处理中的工单可提交审批");
        Zssert.isTrue(ticket.getFlowInstanceId() == null,
                ResultCode.INVALID_PARAMS, "该工单已挂接审批流，不可重复提交");

        Long templateId = resolveTemplateId(ticket, param.getTemplateId());
        FlowInstanceApi.StartResponse startResp = flowInstanceApi.start(FlowInstanceApi.StartReq.builder()
                .templateId(templateId)
                .title(ticket.getTitle())
                .formData(param.getFormData())
                .build());
        Zssert.checkNonNull(startResp, ResultCode.NETWORK_FAILURE, "发起流程失败");
        FlowInstanceApi.InstanceResult instance = startResp.getInstance();
        Zssert.checkNonNull(instance, ResultCode.NETWORK_FAILURE, "发起流程失败");

        TicketService.UpsertDTO result = upsertTicket(ticket, operator, uw -> uw
                        .set(Ticket::getFlowInstanceId, instance.getId())
                        .set(Ticket::getFlowStatus, instance.getStatus())
                        .set(Ticket::getStatus, Ticket.Status.APPROVING),
                TicketSlaService.Action.PAUSE);

        return ProcessResult.success(TicketService.ApprovalDTO.builder()
                .ticket(result.getTicket())
                .instance(instance)
                .build());
    }

    /** 未指定模板时按工单类型绑定的流程编码解析当前环境的模板 ID。 */
    private Long resolveTemplateId(TicketService.TicketDTO ticket, Long templateId) {
        if (templateId != null) {
            return templateId;
        }
        Zssert.checkNonNull(ticket.getTypeId(), ResultCode.INVALID_PARAMS,
                "工单未关联类型且未指定流程模板ID");
        TicketTypeService.TicketTypeDTO type = ticketTypeService.detail(ticket.getTypeId());
        Zssert.isTrue(type.getStatus() == EnableEnum.ENABLE,
                ResultCode.INVALID_PARAMS, "该工单类型已禁用");
        Zssert.checkStringNotEmpty(type.getFlowTemplateCode(), ResultCode.INVALID_PARAMS,
                "工单类型[%s]未绑定审批流程", type.getName());
        FlowTemplateApi.TemplateDTO template = flowTemplateApi.getByCode(
                FlowTemplateApi.ByCodeReq.builder().code(type.getFlowTemplateCode()).build());
        Zssert.checkNonNull(template, ResultCode.NETWORK_FAILURE, "流程模板查询失败");
        Zssert.checkStringNotEmpty(template.getFlowableDefId(), ResultCode.INVALID_PARAMS,
                "流程模板[%s]尚未发布", type.getFlowTemplateCode());
        return template.getId();
    }

    @Data
    public static class Param {
        /** 流程模板ID（一般由工单分类/类型配置，前端传参或后台解析） */
        private Long templateId;
        /** 随流程提交的表单数据（同步作为流程变量） */
        private Map<String, Object> formData;
    }
}
