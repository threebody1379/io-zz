package io.zz.ticket.ticket.event.outer.payload;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 流程实例终态事件体（与 flow {@code FlowInstanceFinishedPayload} 字段一致，按松散解析）。
 * 必须 implements Serializable，四件套注解缺一不可。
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
