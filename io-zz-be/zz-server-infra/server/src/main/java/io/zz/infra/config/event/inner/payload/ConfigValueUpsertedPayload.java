package io.zz.infra.config.event.inner.payload;

import io.zz.infra.config.service.ConfigValueService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 事件体：必须 implements Serializable，四件套注解缺一不可（反序列化依赖无参构造）。
 * 约定携带 newValue / oldValue，便于消费方做变更判断。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConfigValueUpsertedPayload implements Serializable {
    private ConfigValueService.ConfigValueDTO newValue;
    private ConfigValueService.ConfigValueDTO oldValue;
}
