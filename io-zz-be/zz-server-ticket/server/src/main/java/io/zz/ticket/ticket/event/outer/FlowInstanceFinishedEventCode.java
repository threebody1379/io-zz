package io.zz.ticket.ticket.event.outer;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 订阅 flow-server 的对外事件：流程实例审批终态（APPROVED / REJECTED / CANCELLED）。
 * <p>
 * 与 flow {@code TicketFlowEventCode} 同 (serverName, eventName) 配对：{@code getServerName()}
 * 返回事件「来源」服务（flow-server），本服务据此跨服务接收。LOCAL 模式下不跨 JVM，仅占位。
 */
@Getter
@AllArgsConstructor
public enum FlowInstanceFinishedEventCode implements IEventCode {

    FLOW_INSTANCE_FINISHED("flow-instance-finished", "流程实例审批终态（供工单回写状态）"),
    ;

    private static final String FLOW_SERVER = "flow-server";

    private final String eventName;
    private final String desc;

    @Override
    public String getServerName() {
        return FLOW_SERVER;
    }
}
