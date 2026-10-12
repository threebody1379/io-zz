package io.zz.agent.rag.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.agent.rag.entity.Knowledge;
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
 * 知识库。
 * <p>
 * 请求/返回模型定义在 Service 接口内部，Controller 只定义 HTTP 请求体并通过 toReq() 转换。
 */
public interface KnowledgeService {

    IPage<KnowledgeDTO> page(PageReq pageReq);

    List<KnowledgeDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        Long knowledgeDataSourceId;

        String code;
        String name;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        EnableEnum status;

        /**
         * 是否装配 Collection 列表
         */
        @CriteriaField(ignore = true)
        Boolean needCollections;

        /**
         * 是否装配文档列表
         */
        @CriteriaField(ignore = true)
        Boolean needDocuments;

        /**
         * 是否装配所属向量数据源
         */
        @CriteriaField(ignore = true)
        Boolean needDatasource;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<Knowledge, ?>> orderByAsc;

        public QueryWrapper<Knowledge> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Knowledge.class);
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
        Knowledge knowledge;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        KnowledgeDTO knowledge;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class KnowledgeDTO extends Knowledge {
        /**
         * Collection 列表（needCollections = true 时装配）
         */
        List<KnowledgeCollectionService.KnowledgeCollectionDTO> collections;

        /**
         * 文档列表（needDocuments = true 时装配）
         */
        List<KnowledgeDocumentService.KnowledgeDocumentDTO> documents;

        /**
         * 所属向量数据源（needDatasource = true 时装配），对应 {@link Knowledge#knowledgeDataSourceId}
         */
        KnowledgeDataSourceService.KnowledgeDataSourceDTO datasource;
    }
}
