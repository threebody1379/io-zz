package io.zz.infra.mcs.event.inner.payload;

import io.zz.infra.mcs.service.McsMsgService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.beans.BeanUtils;

import java.io.Serializable;

/**
 * 事件体：必须 implements Serializable，四件套注解缺一不可（反序列化依赖无参构造）。
 * 约定携带 newValue / oldValue，便于消费方做变更判断；消息发送为新增，oldValue 通常为 null。
 * simple() 深拷贝是为了去掉 SuperBuilder DTO 在序列化链路上的 builder 干扰。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McsMsgUpsertedPayload implements Serializable {
    private McsMsgService.McsMsgDTO newValue;
    private McsMsgService.McsMsgDTO oldValue;

    public static McsMsgUpsertedPayload of(McsMsgService.McsMsgDTO newValue, McsMsgService.McsMsgDTO oldValue) {
        return McsMsgUpsertedPayload.builder()
                .newValue(newValue)
                .oldValue(oldValue)
                .build();
    }
}
