package io.zz.ticket.ticket.processor.impl;

import io.zz.flow.api.WorkGroupApi;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.ticket.ticket.dao.TicketMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketType;
import io.zz.ticket.ticket.processor.AbstractTicketProcessor;
import io.zz.ticket.ticket.processor.TicketPersonResolver;
import io.zz.ticket.ticket.service.TicketCategoryService;
import io.zz.ticket.ticket.service.TicketService;
import io.zz.ticket.ticket.service.TicketSlaService;
import io.zz.ticket.ticket.service.TicketTypeService;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * 创建工单（工单动作）：类型默认值 → 分类 / 工作组校验 → 初始状态与默认处理人 →
 * SLA 建档 → 按工单类型自动分派。
 * <p>
 * 落库、特性位、审计字段与变更事件统一由 {@link TicketService#upsert} 完成；
 * 本处理器只做创建独有编排，不直接操作 mapper。更新工单请直接调用 {@link TicketService#upsert}。
 */
@Slf4j
@Component
public class CreateTicketProcessor extends AbstractTicketProcessor {

    public CreateTicketProcessor(TicketService ticketService,
                                 TicketMapper ticketMapper,
                                 TicketSlaService ticketSlaService,
                                 TicketTypeService ticketTypeService,
                                 TicketCategoryService ticketCategoryService,
                                 WorkGroupApi workGroupApi,
                                 TicketPersonResolver personResolver) {
        super(ticketService, ticketMapper, ticketSlaService, ticketTypeService,
                ticketCategoryService, workGroupApi, personResolver);
    }

    /** 新建工单状态只允许待处理/处理中；关键状态由审批流驱动。 */
    private void requireInitialStatus(Ticket.Status status) {
        if (status == null) {
            return;
        }
        Zssert.isTrue(status == Ticket.Status.PENDING || status == Ticket.Status.PROCESSING,
                ResultCode.INVALID_PARAMS, "新建工单状态仅支持待处理或处理中");
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Ticket ticket = param.getTicket();
        WebOperator operator = context.getOperator();
        Zssert.checkNonNull(ticket, "工单不能为空");
        Long operatorPersonId = requirePersonId(operator, "操作人不能为空");

        TicketTypeService.TicketTypeDTO ticketType = applyTypeDefaults(ticket);
        if (ticket.getCategoryId() != null) {
            Zssert.check(ticketCategoryService.exists(ticket.getCategoryId()),
                    ResultCode.INVALID_PARAMS, "工单分类不存在");
        }
        if (ticket.getHandleWorkGroupId() != null) {
            List<WorkGroupApi.MemberDTO> members = requireGroupMembers(ticket.getHandleWorkGroupId(),
                    "工作组不存在、已禁用或无可用成员，无法派单");
            if (ticket.getAssigneePersonId() != null) {
                WorkGroupApi.MemberDTO member = members.stream()
                        .filter(e -> e != null && ticket.getAssigneePersonId().equals(e.getPersonId()))
                        .findFirst().orElse(null);
                Zssert.checkNonNull(member, ResultCode.INVALID_PARAMS,
                        "处理人不属于目标工作组或已禁用");
                if (member.getPersonName() != null) {
                    ticket.setAssigneePersonName(member.getPersonName());
                }
            }
        }
        requireInitialStatus(ticket.getStatus());

        // 未指定处理人且未派到工作组时默认当前登录人；派到工作组时保持未指派，供认领/自动分派
        if (ticket.getAssigneePersonId() == null && ticket.getHandleWorkGroupId() == null) {
            ticket.setAssigneePersonId(operatorPersonId);
            ticket.setAssigneePersonName(operator.getOperatorName());
        } else if (ticket.getAssigneePersonId() == null && ticket.getHandleWorkGroupId() != null) {
            Zssert.isTrue(ticket.getStatus() == null || ticket.getStatus() == Ticket.Status.PENDING,
                    ResultCode.INVALID_PARAMS, "派到工作组未指定处理人时状态必须为待处理");
            ticket.setStatus(Ticket.Status.PENDING);
        }

        TicketService.UpsertDTO result = ticketService.upsert(TicketService.UpsertReq.builder()
                .ticket(ticket)
                .sla(ticketSlaService.init(ticket))
                .enableFeatures(param.getEnableFeatures())
                .disableFeatures(param.getDisableFeatures())
                .scene(param.getScene())
                .operator(operator)
                .build());

        if (ticketType != null
                && TicketType.DISPATCH_LEAST_LOAD.equals(ticketType.getDefaultDispatchStrategy())
                && ticket.getHandleWorkGroupId() != null
                && ticket.getAssigneePersonId() == null) {
            try {
                TicketService.UpsertDTO assigned = doAutoAssign(ticket.getId(), ticket.getHandleWorkGroupId(),
                        ticket.getHandleWorkGroupName(), TicketService.AutoAssignStrategy.LEAST_LOAD, operator);
                result.setTicket(assigned.getTicket());
                result.setSla(assigned.getSla());
            } catch (RuntimeException e) {
                result.setAutoAssignFailed(true);
                result.setAutoAssignMessage(e.getMessage());
                log.warn("[ticket] 工单 {} 按类型自动分配失败，保持待认领：{}", ticket.getId(), e.getMessage());
            }
        }
        return ProcessResult.success(result);
    }

    /** 创建参数：与 HTTP 请求体字段一致，操作人由 ProcessContext 统一提供。 */
    @Data
    public static class Param {
        private Ticket ticket;
        private Set<Ticket.Feature> enableFeatures;
        private Set<Ticket.Feature> disableFeatures;
        private String scene;
    }
}
