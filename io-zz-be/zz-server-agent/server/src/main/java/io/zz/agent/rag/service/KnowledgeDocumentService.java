package io.zz.agent.rag.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.agent.rag.entity.KnowledgeDocument;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/**
 * 知识库文档。
 */
public interface KnowledgeDocumentService {

    IPage<KnowledgeDocumentDTO> page(PageReq pageReq);

    List<KnowledgeDocumentDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        Long knowledgeId;

        @CriteriaField(field = "knowledge_id", operator = Operator.IN)
        Set<Long> knowledgeIds;

        Long knowledgeCollectionId;

        @CriteriaField(field = "knowledge_collection_id", operator = Operator.IN)
        Set<Long> knowledgeCollectionIds;

        String title;

        @CriteriaField(field = "title", operator = Operator.LIKE)
        String titleLike;

        EnableEnum status;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<KnowledgeDocument, ?>> orderByAsc;

        public QueryWrapper<KnowledgeDocument> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, KnowledgeDocument.class);
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;

        @CriteriaField(ignore = true)
        Integer pageSize;

        @CriteriaField(ignore = true)
        List<String> sort;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        KnowledgeDocument document;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        KnowledgeDocumentDTO document;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class KnowledgeDocumentDTO extends KnowledgeDocument {
    }
}
