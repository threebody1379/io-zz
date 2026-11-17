package io.zz.ticket.ticket.event.outer.handler;

import io.zz.support.common.web.WebOperator;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.ticket.ticket.event.outer.FlowInstanceFinishedEventCode;
import io.zz.ticket.ticket.event.outer.payload.FlowInstanceFinishedPayload;
import io.zz.ticket.ticket.processor.TicketProcessor;
import io.zz.ticket.ticket.service.TicketService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 消费 flow-server 的流程终态事件，回写工单状态（APPROVED→RESOLVED；REJECTED/CANCELLED→PROCESSING）。
 * 消费逻辑必须幂等（MQ 可能重复投递）。handler 别名固定格式 "onEvent@FlowInstanceFinishedHandler"。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FlowInstanceFinishedHandler {
    private final EventConsumer eventConsumer;
    private final TicketService ticketService;

    public void onEvent(Event event, EventConsumer.Context context) {
        FlowInstanceFinishedPayload payload = event.normalize(FlowInstanceFinishedPayload.class);
        log.info("[ticket] 收到流程终态事件：instanceId={}, status={}", payload.getInstanceId(), payload.getStatus());
        // 事件是内部驱动，无登录操作人；按统一动作入口分发，操作人固定为系统
        ticketService.process(TicketService.ProcessReq.builder()
                .action(TicketProcessor.Action.APPLY_FLOW_RESULT)
                .params(Map.of("instanceId", payload.getInstanceId(), "flowStatus", payload.getStatus()))
                .operator(WebOperator.SYS)
                .build());
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(FlowInstanceFinishedEventCode.FLOW_INSTANCE_FINISHED,
                this::onEvent, "onEvent@FlowInstanceFinishedHandler");
    }
}
