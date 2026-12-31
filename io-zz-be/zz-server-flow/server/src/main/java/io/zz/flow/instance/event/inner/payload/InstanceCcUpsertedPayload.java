package io.zz.flow.instance.event.inner.payload;

import io.zz.flow.instance.service.InstanceCcService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 抄送记录变更事件体：抄送记录只新增不修改，{@code oldValue} 恒为 null。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InstanceCcUpsertedPayload implements Serializable {
    private InstanceCcService.InstanceCcDTO oldValue;
    private InstanceCcService.InstanceCcDTO newValue;
}
