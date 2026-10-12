package io.zz.agent.rag.service;

import io.zz.agent.rag.entity.Knowledge;
import io.zz.agent.rag.entity.KnowledgeCollection;
import io.zz.agent.rag.entity.KnowledgeDataSource;
import io.zz.agent.rag.entity.KnowledgeDocument;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * rag 域 Bean 转换器。
 */
@Mapper(componentModel = "spring", implementationName = "RagBeanConverterImpl")
public interface RagBeanConverter {

    /**
     * 必须禁用 builder 模式：DTO 带 @SuperBuilder，MapStruct 1.6 默认走 builder 会因
     * getter 推断的属性名与 builder 方法名大小写不匹配而静默丢字段。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    KnowledgeService.KnowledgeDTO fromKnowledge(Knowledge knowledge);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    KnowledgeCollectionService.KnowledgeCollectionDTO fromKnowledgeCollection(KnowledgeCollection collection);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    KnowledgeDataSourceService.KnowledgeDataSourceDTO fromKnowledgeDataSource(KnowledgeDataSource dataSource);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    KnowledgeDocumentService.KnowledgeDocumentDTO fromKnowledgeDocument(KnowledgeDocument document);
}
