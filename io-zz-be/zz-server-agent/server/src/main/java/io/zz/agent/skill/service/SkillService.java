package io.zz.agent.skill.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.agent.skill.entity.Skill;
import io.zz.agent.skill.entity.SkillTool;
import io.zz.agent.skill.service.SkillToolService;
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
 * 用户技能。
 */
public interface SkillService {

    IPage<SkillDTO> page(PageReq pageReq);

    List<SkillDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        String code;
        String name;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        EnableEnum status;

        /**
         * 是否装配工具列表
         */
        @CriteriaField(ignore = true)
        Boolean needTools;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<Skill, ?>> orderByAsc;

        public QueryWrapper<Skill> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Skill.class);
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
        Skill skill;

        /**
         * 工具项：无 id 新增、有 id 更新
         */
        List<SkillTool> tools;

        /**
         * 待解除的工具关联 id（{@code skill_tool.id}），传入即删除对应子表记录
         */
        Set<Long> disableTools;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        SkillDTO skill;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class SkillDTO extends Skill {
        /**
         * 工具（needTools = true 时装配）
         */
        private List<SkillToolService.SkillToolDTO> tools;
    }
}
