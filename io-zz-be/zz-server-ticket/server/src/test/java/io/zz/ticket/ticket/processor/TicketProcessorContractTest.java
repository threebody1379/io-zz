package io.zz.ticket.ticket.processor;

import io.zz.support.common.web.WebOperator;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.processor.impl.AssignTicketProcessor;
import io.zz.ticket.ticket.processor.impl.ApplyFlowResultProcessor;
import io.zz.ticket.ticket.processor.impl.CreateTicketProcessor;
import io.zz.ticket.ticket.service.TicketService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 动作分发契约单测：请求参数 → 处理器私有 Param 解析、ProcessResult 强类型取值、Action 与处理器类型匹配。
 */
class TicketProcessorContractTest {

    @Test
    void shouldParseCreateParams() {
        TicketProcessor.ProcessContext context = TicketProcessor.ProcessContext.builder()
                .action(TicketProcessor.Action.CREATE)
                .params(Map.of(
                        "ticket", Ticket.builder().title("报障").status(Ticket.Status.PENDING).build(),
                        "enableFeatures", List.of("PINNED"),
                        "scene", "创建工单"))
                .operator(WebOperator.SYS)
                .build();

        CreateTicketProcessor.Param param = context.params(CreateTicketProcessor.Param.class);

        assertEquals("报障", param.getTicket().getTitle());
        assertEquals(Ticket.Status.PENDING, param.getTicket().getStatus());
        assertEquals(Set.of(Ticket.Feature.PINNED), param.getEnableFeatures());
        assertEquals("创建工单", param.getScene());
    }

    @Test
    void shouldParseAssignAndApplyFlowResultParams() {
        TicketProcessor.ProcessContext assignContext = TicketProcessor.ProcessContext.builder()
                .action(TicketProcessor.Action.ASSIGN)
                .params(Map.of("assigneePersonId", 7, "assigneePersonName", "张三"))
                .build();
        AssignTicketProcessor.Param assign = assignContext.params(AssignTicketProcessor.Param.class);
        assertEquals(7L, assign.getAssigneePersonId());
        assertEquals("张三", assign.getAssigneePersonName());

        TicketProcessor.ProcessContext applyContext = TicketProcessor.ProcessContext.builder()
                .action(TicketProcessor.Action.APPLY_FLOW_RESULT)
                .params(Map.of("instanceId", 9, "flowStatus", "APPROVED"))
                .build();
        ApplyFlowResultProcessor.Param apply = applyContext.params(ApplyFlowResultProcessor.Param.class);
        assertEquals(9L, apply.getInstanceId());
        assertEquals("APPROVED", apply.getFlowStatus());
    }

    @Test
    void shouldReturnTypedResult() {
        TicketService.UpsertDTO dto = TicketService.UpsertDTO.builder().build();

        TicketProcessor.ProcessResult result = TicketProcessor.ProcessResult.success(dto);

        assertSame(dto, result.data(TicketService.UpsertDTO.class));
    }

    @Test
    void everyActionShouldPointToMatchingProcessorType() {
        for (TicketProcessor.Action action : TicketProcessor.Action.values()) {
            assertTrue(TicketProcessor.class.isAssignableFrom(action.getProcessor()),
                    "工单动作未指向 TicketProcessor 实现: " + action);
        }
    }
}
