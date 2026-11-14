package io.zz.flow.instance.event.inner.payload;

import io.zz.flow.instance.service.InstanceService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 流程实例变更事件体：携带变更前后快照，便于消费方按字段判定发生了什么。
 * <p>
 * 新增时 oldValue 为 null；反序列化依赖无参构造，四个 lombok 注解不可裁剪。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InstanceUpsertedPayload implements Serializable {
    private InstanceService.InstanceDTO newValue;
    private InstanceService.InstanceDTO oldValue;
}
