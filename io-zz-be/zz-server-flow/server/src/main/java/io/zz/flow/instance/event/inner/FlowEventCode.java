package io.zz.flow.instance.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 流程服务内事件码：统一维护「引擎推进信号」与「业务表数据变更」两类事件。
 * <p>
 * 1. {@link #FLOW_INSTANCE_CHANGED}：Flowable 引擎推进了某个流程实例，需要同步待办 / 抄送 / 终态的
 *    信号，事件体只带引擎流程实例ID，消费方按引擎权威状态重放同步逻辑（不是数据变更事件）；
 * 2. {@link #INSTANCE_UPSERTED} / {@link #INSTANCE_TASK_UPSERTED} / {@link #INSTANCE_CC_UPSERTED}：
 *    业务表真实写入后的数据变更事件，分别由 {@code InstanceService#upsert} /
 *    {@code InstanceTaskService#upsert} / {@code InstanceCcService#upsert} 发出，
 *    事件体携带变更前后快照（新增时 oldValue 为 null）。
 * <p>
 * 事件名用小写中划线，常量名用大写下划线 + 语义后缀（_CHANGED / _UPSERTED）。
 */
@Getter
@AllArgsConstructor
public enum FlowEventCode implements IEventCode {
    FLOW_INSTANCE_CHANGED("flow-instance-changed", "流程实例运行时变更（需同步）"),
    INSTANCE_UPSERTED("instance-upserted", "流程实例变更"),
    INSTANCE_TASK_UPSERTED("instance-task-upserted", "审批任务变更"),
    INSTANCE_CC_UPSERTED("instance-cc-upserted", "抄送记录变更"),
    ;

    private final String eventName;
    private final String desc;
}
