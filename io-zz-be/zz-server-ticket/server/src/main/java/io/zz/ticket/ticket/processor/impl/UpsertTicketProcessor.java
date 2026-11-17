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

        // 旧值：用于特性位叠加与事件 oldValue
        TicketService.TicketDTO exist = Optional.ofNullable(ticket.getId())
                .map(this::requireTicket).orElse(null);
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
        if (ticket.getId() == null) {
            // 未指定处理人且未派到工作组时默认当前登录人；派到工作组时保持未指派，供认领/自动分派
            if (ticket.getAssigneeId() == null && ticket.getHandleWorkGroupId() == null) {
                ticket.setAssigneeId(operator.getOperatorId());
                ticket.setAssigneeName(operator.getOperatorName());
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
        return ProcessResult.success(TicketService.UpsertDTO.builder().ticket(upserted).build());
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
