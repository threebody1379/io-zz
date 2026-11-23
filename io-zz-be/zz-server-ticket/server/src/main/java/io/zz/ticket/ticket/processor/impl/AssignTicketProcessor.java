package io.zz.ticket.ticket.processor.impl;

import io.zz.flow.api.WorkGroupApi;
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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
                                 TicketPersonResolver personResolver) {
        super(ticketService, ticketMapper, ticketSlaService, ticketTypeService,
                ticketCategoryService, workGroupApi, personResolver);
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        requirePersonId(operator, "请先登录后再分派工单");
        Zssert.isTrue(param.getAssigneePersonId() != null || param.getHandleWorkGroupId() != null,
                ResultCode.INVALID_PARAMS, "处理人或处理工作组至少指定一个");
        TicketService.TicketDTO ticket = context.requireTicket();
        requireActiveStatus(ticket, "分派");

        Long groupId = param.getHandleWorkGroupId() != null
                ? param.getHandleWorkGroupId() : ticket.getHandleWorkGroupId();
        String groupName = param.getHandleWorkGroupName() != null
                ? param.getHandleWorkGroupName() : ticket.getHandleWorkGroupName();
        Map<Long, WorkGroupApi.MemberDTO> memberMap = new LinkedHashMap<>();
        if (groupId != null) {
            List<WorkGroupApi.MemberDTO> members = requireGroupMembers(groupId,
                    "工作组不存在、已禁用或无可用成员，无法分派");
            for (WorkGroupApi.MemberDTO member : members) {
                if (member != null && member.getPersonId() != null) {
                    memberMap.putIfAbsent(member.getPersonId(), member);
                }
            }
            Zssert.isTrue(!memberMap.isEmpty(), ResultCode.INVALID_PARAMS,
                    "工作组无可用成员，无法分派");
        }

        Long assigneePersonId = param.getAssigneePersonId();
        String assigneePersonName = param.getAssigneePersonName();
        if (assigneePersonId != null && !memberMap.isEmpty()) {
            WorkGroupApi.MemberDTO member = memberMap.get(assigneePersonId);
            Zssert.checkNonNull(member, ResultCode.INVALID_PARAMS, "处理人不属于目标工作组或已禁用");
            assigneePersonName = member.getPersonName() != null
                    ? member.getPersonName() : String.valueOf(assigneePersonId);
        } else if (assigneePersonId != null && assigneePersonName == null) {
            assigneePersonName = String.valueOf(assigneePersonId);
        }

        List<TicketSlaService.Action> actions = new ArrayList<>();
        if (assigneePersonId != null) {
            actions.add(TicketSlaService.Action.RESPOND);
        }
        final String normalizedAssigneePersonName = assigneePersonName;
        TicketService.UpsertDTO result = upsertTicket(ticket, operator, uw -> uw
                .set(Ticket::getHandleWorkGroupId, groupId)
                .set(Ticket::getHandleWorkGroupName, groupName)
                .set(Ticket::getAssigneePersonId, assigneePersonId)
                .set(Ticket::getAssigneePersonName, normalizedAssigneePersonName)
                .set(Ticket::getFeature, ticket.getFeature())
                .set(Ticket::getStatus, assigneePersonId != null
                        ? Ticket.Status.PROCESSING : Ticket.Status.PENDING),
                actions.toArray(new TicketSlaService.Action[0]));
        return ProcessResult.success(result);
    }

    @Data
    public static class Param {
        private Long assigneePersonId;
        private String assigneePersonName;
        private Long handleWorkGroupId;
        private String handleWorkGroupName;
    }
}
