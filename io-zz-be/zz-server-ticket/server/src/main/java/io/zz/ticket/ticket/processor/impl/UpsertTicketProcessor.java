package io.zz.ticket.ticket.processor.impl;

import io.zz.flow.api.WorkGroupApi;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import io.zz.ticket.ticket.dao.TicketMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSla;
import io.zz.ticket.ticket.entity.TicketType;
import io.zz.ticket.ticket.event.inner.TicketEventCode;
import io.zz.ticket.ticket.event.inner.payload.TicketUpsertedPayload;
import io.zz.ticket.ticket.processor.AbstractTicketProcessor;
import io.zz.ticket.ticket.service.TicketCategoryService;
import io.zz.ticket.ticket.service.TicketService;
import io.zz.ticket.ticket.service.TicketSlaService;
import io.zz.ticket.ticket.service.TicketTypeService;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 新增 / 更新工单（工单动作）：类型默认值 → 分类校验 → 特性位叠加 → SLA 建档/暂停恢复 →
 * 按工单类型自动分派 → 发 TICKET_UPSERTED 事件。
 * <p>
 * id 为空=新增，非空=局部更新；只有实际写库成功才发变更事件。
 */
@Slf4j
@Component
public class UpsertTicketProcessor extends AbstractTicketProcessor {

    public UpsertTicketProcessor(TicketService ticketService,
                                 TicketMapper ticketMapper,
                                 TicketSlaService ticketSlaService,
                                 TicketTypeService ticketTypeService,
                                 TicketCategoryService ticketCategoryService,
                                 WorkGroupApi workGroupApi,
                                 EventProducer eventProducer) {
        super(ticketService, ticketMapper, ticketSlaService, ticketTypeService,
                ticketCategoryService, workGroupApi, eventProducer);
    }

    /** 新建工单状态只允许待处理/处理中；关键状态由审批流驱动。 */
    private void requireInitialStatus(Ticket.Status status) {
        if (status == null) {
            return;
        }
        Zssert.isTrue(status == Ticket.Status.PENDING || status == Ticket.Status.PROCESSING,
                ResultCode.INVALID_PARAMS, "新建工单状态仅支持待处理或处理中");
    }

    /** 编辑工单不得直接改到审批中/终态，也不得从这些状态通过编辑改出。 */
    private void requireStatusChange(TicketService.TicketDTO exist, Ticket.Status to) {
        if (exist == null || to == null || to == exist.getStatus()) {
            return;
        }
        Ticket.Status from = exist.getStatus();
        Zssert.isTrue(!isTerminal(from) && from != Ticket.Status.APPROVING,
                ResultCode.INVALID_PARAMS, "审批中或已完结工单不能通过编辑变更状态");
        Zssert.isTrue(to == Ticket.Status.PENDING || to == Ticket.Status.PROCESSING,
                ResultCode.INVALID_PARAMS, "审批中/终态由审批流驱动，不能通过编辑直接设置");
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        Ticket ticket = param.getTicket();
        WebOperator operator = context.getOperator();
        Zssert.checkNonNull(ticket, "工单不能为空");
        requireOperatorId(operator, "操作人不能为空");

        TicketTypeService.TicketTypeDTO ticketType = applyTypeDefaults(ticket);
        if (ticket.getCategoryId() != null) {
            Zssert.check(ticketCategoryService.exists(ticket.getCategoryId()),
                    ResultCode.INVALID_PARAMS, "工单分类不存在");
        }
        if (ticket.getHandleWorkGroupId() != null) {
            List<WorkGroupApi.MemberDTO> members = requireGroupMembers(ticket.getHandleWorkGroupId(),
                    "工作组不存在、已禁用或无可用成员，无法派单");
            if (ticket.getAssigneeId() != null) {
                WorkGroupApi.MemberDTO member = members.stream()
                        .filter(e -> e != null && ticket.getAssigneeId().equals(e.getUserId()))
                        .findFirst().orElse(null);
                Zssert.checkNonNull(member, ResultCode.INVALID_PARAMS,
                        "处理人不属于目标工作组或已禁用");
                if (member.getUserName() != null) {
                    ticket.setAssigneeName(member.getUserName());
                }
            }
        }

        // 旧值：用于特性位叠加与事件 oldValue
        TicketService.TicketDTO exist = Optional.ofNullable(ticket.getId())
                .map(this::requireTicket).orElse(null);
        if (ticket.getId() == null) {
            requireInitialStatus(ticket.getStatus());
        } else {
            requireStatusChange(exist, ticket.getStatus());
        }
        if (!CollectionUtils.isEmpty(param.getEnableFeatures())
                || !CollectionUtils.isEmpty(param.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Ticket::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature,
                    Optional.ofNullable(param.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature,
                    Optional.ofNullable(param.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            ticket.setFeature(feature);
        }

        boolean isChanged;
        boolean autoAssignFailed = false;
        String autoAssignMessage = null;
        if (ticket.getId() == null) {
            // 未指定处理人且未派到工作组时默认当前登录人；派到工作组时保持未指派，供认领/自动分派
            if (ticket.getAssigneeId() == null && ticket.getHandleWorkGroupId() == null) {
                ticket.setAssigneeId(operator.getOperatorId());
                ticket.setAssigneeName(operator.getOperatorName());
            } else if (ticket.getAssigneeId() == null && ticket.getHandleWorkGroupId() != null) {
                Zssert.isTrue(ticket.getStatus() == null || ticket.getStatus() == Ticket.Status.PENDING,
                        ResultCode.INVALID_PARAMS, "派到工作组未指定处理人时状态必须为待处理");
                ticket.setStatus(Ticket.Status.PENDING);
            }
            insertTicket(ticket, operator);
            TicketSla sla = ticketSlaService.init(ticket);
            isChanged = true;
            if (sla != null) {
                sla.setTicketId(ticket.getId());
                ticketSlaService.upsert(TicketSlaService.UpsertReq.builder()
                        .sla(sla)
                        .operator(operator)
                        .build());
            }
            if (ticketType != null
                    && TicketType.DISPATCH_LEAST_LOAD.equals(ticketType.getDefaultDispatchStrategy())
                    && ticket.getHandleWorkGroupId() != null
                    && ticket.getAssigneeId() == null) {
                try {
                    doAutoAssign(ticket.getId(), ticket.getHandleWorkGroupId(),
                            ticket.getHandleWorkGroupName(), TicketService.AutoAssignStrategy.LEAST_LOAD,
                            operator);
                } catch (RuntimeException e) {
                    autoAssignFailed = true;
                    autoAssignMessage = e.getMessage();
                    log.warn("[ticket] 工单 {} 按类型自动分配失败，保持待认领：{}", ticket.getId(), e.getMessage());
                }
            }
        } else {
            if (exist != null && ticket.getStatus() != null && ticket.getStatus() != exist.getStatus()) {
                TicketSlaService.Action action = slaActionFor(exist.getStatus(), ticket.getStatus());
                if (action != null) {
                    slaAction(exist, operator, action);
                }
            }
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，updateTicket 内部已兜底
            isChanged = MybatisPlusHelper.nonNullContent(ticket, "id") && updateTicket(ticket, operator);
        }

        TicketService.TicketDTO upserted = reload(ticket.getId());
        if (isChanged) {
            eventProducer.send(TicketEventCode.TICKET_UPSERTED,
                    TicketUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return ProcessResult.success(TicketService.UpsertDTO.builder()
                .ticket(upserted)
                .autoAssignFailed(autoAssignFailed)
                .autoAssignMessage(autoAssignMessage)
                .build());
    }

    /** 更新参数：与 HTTP 请求体字段一致，操作人由 ProcessContext 统一提供。 */
    @Data
    public static class Param {
        private Ticket ticket;
        private Set<Ticket.Feature> enableFeatures;
        private Set<Ticket.Feature> disableFeatures;
        private String scene;
    }
}
