package io.zz.flow.instance.event.inner.payload;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 流程实例运行时变更事件体。
 * <p>
 * 具体变更（新增待办 / 抄送 / 终态）仍由消费方读引擎权威状态得出，事件体只做「提示」：
 * <ul>
 * <li>{@code processInstanceId}：唯一必填，幂等重放的定位键；</li>
 * <li>{@code tenantId}：引擎业务线程有租户上下文时带上，消费方可省掉跨租户反查；
 *     异步执行器线程取不到时为 null，消费端回退反查；</li>
 * <li>{@code eventTypes}：本轮合并的引擎事件类型，消费端据此只跑必要的同步分支，
 *     为空 / 不认识的类型按全量重放处理；</li>
 * <li>{@code occurredAt}：首次登记时间（epoch millis），用于观测发布 / 消费延迟。</li>
 * </ul>
 * 事件体是提示而非指令：乱序、重复投递、提示缺失都不会破坏一致性，最终由低频全量兜底覆盖。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FlowInstanceChangedPayload implements Serializable {
    /** Flowable 流程实例ID */
    private String processInstanceId;
    /** 租户ID（可空，消费端回退跨租户反查） */
    private Long tenantId;
    /** 合并的引擎事件类型（FlowableEngineEventType#name） */
    private List<String> eventTypes;
    /** 首次登记时间（epoch millis） */
    private Long occurredAt;
}
