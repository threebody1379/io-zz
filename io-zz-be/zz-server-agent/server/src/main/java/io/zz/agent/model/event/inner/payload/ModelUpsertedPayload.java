package io.zz.agent.model.event.inner.payload;

import io.zz.agent.model.service.ModelService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 事件体：必须 implements Serializable，四件套注解缺一不可（反序列化依赖无参构造）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModelUpsertedPayload implements Serializable {
    private ModelService.ModelDTO newValue;
    private ModelService.ModelDTO oldValue;
}
