package io.zz.ticket.ticket.processor.impl;

import io.zz.flow.api.WorkGroupApi;
import io.zz.support.common.web.WebOperator;
import io.zz.support.redis.lock.DistributedLock;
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
 * 自动分派（工单动作）：分布式锁内按策略从启用工作组选择处理人，写入处理人并置 PROCESSING。
 * <p>
 * 仅处理未指派处理人的工单；已有处理人请用 ASSIGN 转派。具体选人与 CAS 落库逻辑
 * 复用 {@link AbstractTicketProcessor#doAutoAssign}，与建单时的按类型自动分派口径一致。
 */
@Component
public class AutoAssignTicketProcessor extends AbstractTicketProcessor {

    private final DistributedLock distributedLock;

    public AutoAssignTicketProcessor(TicketService ticketService,
                                     TicketMapper ticketMapper,
                                     TicketSlaService ticketSlaService,
                                     TicketTypeService ticketTypeService,
                                     TicketCategoryService ticketCategoryService,
                                     WorkGroupApi workGroupApi,
                                     TicketPersonResolver personResolver,
                                     DistributedLock distributedLock) {
        super(ticketService, ticketMapper, ticketSlaService, ticketTypeService,
                ticketCategoryService, workGroupApi, personResolver);
        this.distributedLock = distributedLock;
    }

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Param param = context.params(Param.class);
        WebOperator operator = context.getOperator();
        requirePersonId(operator, "请先登录后再自动分派工单");
        Long ticketId = context.requireTicket().getId();

        return ProcessResult.success(distributedLock.execute("ticket:auto-assign", ticketId,
                () -> doAutoAssign(ticketId, param.getHandleWorkGroupId(),
                        param.getHandleWorkGroupName(), param.getStrategy(), operator)));
    }

    @Data
    public static class Param {
        /** 工作组ID；不传时使用工单已有工作组 */
        private Long handleWorkGroupId;
        /** 工作组名称快照；不传时使用工单已有名称 */
        private String handleWorkGroupName;
        /** 分派策略，空值按 LEAST_LOAD 处理 */
        private TicketService.AutoAssignStrategy strategy;
    }
}
