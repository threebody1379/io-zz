package io.zz.agent.rag.event.inner.payload;

import io.zz.agent.rag.service.KnowledgeDataSourceService;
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
public class KnowledgeDataSourceUpsertedPayload implements Serializable {
    private KnowledgeDataSourceService.KnowledgeDataSourceDTO newValue;
    private KnowledgeDataSourceService.KnowledgeDataSourceDTO oldValue;
}
