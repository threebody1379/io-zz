package io.zz.agent.agent.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.entity.AgentKnowledge;
import io.zz.agent.agent.entity.AgentSkill;
import io.zz.agent.agent.entity.AgentTool;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 智能体配置。
 * <p>
 * 技能（{@link AgentSkill}）与工具（{@link AgentTool}）随主表一起提交：无 id 新增、有 id 更新。
 */
public interface AgentDslService {

    IPage<AgentDslDTO> page(PageReq pageReq);

    List<AgentDslDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    Optional<AgentDslDTO> getByCode(String code);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        String code;

        @CriteriaField(field = "code", operator = Operator.IN)
        Set<String> codes;

        String name;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        AgentDsl.Type type;
        EnableEnum status;

        /**
         * 是否装配技能列表
         */
        @CriteriaField(ignore = true)
        Boolean needSkills;

        /**
         * 是否装配工具列表
         */
        @CriteriaField(ignore = true)
        Boolean needTools;

        /**
         * 是否装配知识库列表
         */
        @CriteriaField(ignore = true)
        Boolean needKnowledges;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<AgentDsl, ?>> orderByAsc;

        public QueryWrapper<AgentDsl> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, AgentDsl.class);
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
        AgentDsl agent;

        /**
         * 技能项：无 id 新增、有 id 更新
         */
        List<AgentSkill> skills;

        /**
         * 工具项：无 id 新增、有 id 更新
         */
        List<AgentTool> tools;

        /**
         * 待解除的技能关联 id（{@code agent_skill.id}），传入即删除对应子表记录
         */
        Set<Long> disableSkills;

        /**
         * 待解除的工具关联 id（{@code agent_tool.id}），传入即删除对应子表记录
         */
        Set<Long> disableTools;

        /**
         * 知识库项：无 id 新增、有 id 更新
         */
        List<AgentKnowledge> knowledges;

        /**
         * 待解除的知识库关联 id（{@code agent_knowledge.id}），传入即删除对应子表记录
         */
        Set<Long> disableKnowledges;

        Set<AgentDsl.Feature> enableFeatures;
        Set<AgentDsl.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        AgentDslDTO agent;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class AgentDslDTO extends AgentDsl {
        /**
         * 技能（needSkills = true 时装配）
         */
        private List<AgentSkillService.AgentSkillDTO> skills;

        /**
         * 工具（needTools = true 时装配）
         */
        private List<AgentToolService.AgentToolDTO> tools;

        /**
         * 知识库（needKnowledges = true 时装配）
         */
        private List<AgentKnowledgeService.AgentKnowledgeDTO> knowledges;

        public Set<AgentDsl.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(AgentDsl.Feature.values(), getFeature());
        }
    }
}
