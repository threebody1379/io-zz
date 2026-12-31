package io.zz.flow.template.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.flow.template.entity.Template;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 审批流程定义（模板）查询与维护。
 * <p>
 * 模板为扁平单表（非树形），归属某个流程分类（categoryId 必填）；
 * flowableDefId 由手动发布（deploy）后回写，不接受前端传入；version 随流程定义发布递增，编辑基础信息不变。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface TemplateService {

    IPage<TemplateDTO> page(PageReq pageReq);

    List<TemplateDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 将模板当前的 BPMN 定义部署到 Flowable，并回写 flowableDefId / version
     */
    DeployDTO deploy(DeployReq deployReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        // 属性名 ids ≠ 列名 id，必须显式映射；集合默认 IN
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        /** 所属流程分类ID */
        Long categoryId;
        /** 关联表单ID */
        Long formId;
        String code;
        // name 模糊查询：前端按名称搜索流程
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        Template.Status status;
        Template.StartScopeEnum startScope;
        Long ownerPersonId;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Template, Long>> orderByAsc;

        public QueryWrapper<Template> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Template.class);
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

    /**
     * 统计条件继承 ListReq（统计条件与列表条件一致），只多一个统计描述
     */
    @Data
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Template template;
        /** 本次要置位的特性位（基于库中旧值叠加） */
        Set<Template.Feature> enableFeatures;
        /** 本次要清除的特性位 */
        Set<Template.Feature> disableFeatures;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        TemplateDTO template;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class DeployReq {
        /** 流程模板ID */
        Long id;
        WebOperator operator;
    }

    /**
     * 部署结果：template 已回写 flowableDefId / version
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class DeployDTO {
        TemplateDTO template;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class TemplateDTO extends Template {

        /**
         * 已启用的特性位集合（由 feature 值反推，供前端展示）
         */
        public Set<Template.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(Template.Feature.values(), getFeature());
        }
    }
}
