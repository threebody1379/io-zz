package io.zz.flow.instance.event.inner.payload;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 流程实例运行时变更事件体：只带引擎流程实例ID。
 * <p>
 * 引擎事件线程没有租户上下文，租户由消费方按该 ID 跨租户反查；具体变更（新增待办 / 抄送 / 终态）
 * 由消费方读引擎权威状态得出，避免事件体与引擎状态不一致，也便于重复投递时幂等重放。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FlowInstanceChangedPayload implements Serializable {
    /** Flowable 流程实例ID */
    private String processInstanceId;
}
