package io.zz.agent.rag.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.agent.rag.entity.KnowledgeCollection;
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
 * 知识库 Collection。
 */
public interface KnowledgeCollectionService {

    IPage<KnowledgeCollectionDTO> page(PageReq pageReq);

    List<KnowledgeCollectionDTO> list(ListReq listReq);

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

        String name;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        EnableEnum status;

        /**
         * 是否装配文档列表
         */
        @CriteriaField(ignore = true)
        Boolean needDocuments;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<KnowledgeCollection, ?>> orderByAsc;

        public QueryWrapper<KnowledgeCollection> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, KnowledgeCollection.class);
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
        KnowledgeCollection collection;

        /**
         * 是否依据 knowledgeId 关联的数据源在向量库新建真实 collection；
         * true：按本记录的 name 作为真实 collection 名称调用 DataSourceProvider 建库；
         * false：复用向量库中已存在的 collection，会校验其确实存在
         */
        Boolean initCollection;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        KnowledgeCollectionDTO collection;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class KnowledgeCollectionDTO extends KnowledgeCollection {
        /**
         * 文档列表（needDocuments = true 时装配）
         */
        List<KnowledgeDocumentService.KnowledgeDocumentDTO> documents;
    }
}
