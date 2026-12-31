package io.zz.flow.instance.event.outer.payload;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 流程实例终态事件体：必须 implements Serializable，四件套注解缺一不可。
 * 只带「业务回填」所需的极小字段：流程实例ID + 终态，ticket-server 据此反查工单并回写状态。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FlowInstanceFinishedPayload implements Serializable {
    /** 流程实例ID（flow_instance.id） */
    private Long instanceId;
    /** 终态：APPROVED / REJECTED / CANCELLED */
    private String status;
}
