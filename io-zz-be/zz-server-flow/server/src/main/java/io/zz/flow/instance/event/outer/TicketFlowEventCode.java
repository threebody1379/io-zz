package io.zz.flow.instance.event.outer;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 对外事件：流程实例审批终态（APPROVED / REJECTED / CANCELLED）通知 ticket-server。
 * <p>
 * 与 {@link IamEventCode} 同构：{@code getServerName()} 返回事件「来源」服务（flow-server），
 * 订阅方（ticket-server）用相同的 (serverName, eventName) 注册 handler 即可跨服务接收。
 * 跨服务投递依赖 MQ（event-supplier=ROCKETMQ）；LOCAL 模式不跨 JVM，仅作占位。
 */
@Getter
@AllArgsConstructor
public enum TicketFlowEventCode implements IEventCode {

    FLOW_INSTANCE_FINISHED("flow-instance-finished", "流程实例审批终态（供工单等外部业务回写状态）"),
    ;

    private static final String FLOW_SERVER = "flow-server";

    private final String eventName;
    private final String desc;

    @Override
    public String getServerName() {
        return FLOW_SERVER;
    }
}
