package io.zz.agent.agent.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.agent.agent.entity.AgentKnowledge;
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
 * 智能体-知识库关联。
 */
public interface AgentKnowledgeService {

    IPage<AgentKnowledgeDTO> page(PageReq pageReq);

    List<AgentKnowledgeDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        Long agentId;

        @CriteriaField(field = "agent_id", operator = Operator.IN)
        Set<Long> agentIds;

        Long knowledgeId;

        @CriteriaField(field = "knowledge_id", operator = Operator.IN)
        Set<Long> knowledgeIds;

        String knowledgeCode;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<AgentKnowledge, ?>> orderByAsc;

        public QueryWrapper<AgentKnowledge> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, AgentKnowledge.class);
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
        AgentKnowledge knowledge;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        AgentKnowledgeDTO knowledge;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class AgentKnowledgeDTO extends AgentKnowledge {
    }
}
