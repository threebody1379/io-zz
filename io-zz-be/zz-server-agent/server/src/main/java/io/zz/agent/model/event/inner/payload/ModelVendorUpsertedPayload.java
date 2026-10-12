package io.zz.agent.model.event.inner.payload;

import io.zz.agent.model.service.ModelVendorService;
import lombok.*;

import java.io.Serializable;

/**
 * 事件体：必须 implements Serializable，四件套注解缺一不可（反序列化依赖无参构造）。
 * 约定携带 newValue / oldValue，便于消费方做变更判断。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModelVendorUpsertedPayload implements Serializable {
    private ModelVendorService.VendorDTO newValue;
    private ModelVendorService.VendorDTO oldValue;
}
