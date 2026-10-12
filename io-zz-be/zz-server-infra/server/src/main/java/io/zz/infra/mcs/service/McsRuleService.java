package io.zz.infra.mcs.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.mcs.entity.McsRule;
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
import java.util.Set;

/**
 * 消息规则：管理端维护（模板 + 渠道开关），发送消息时按 code 定位规则。
 * <p>
 * 规则为全局配置（不带 orgId），管理端列表是全租户数据，访问入口需由接口权限（角色/菜单）控制。
 * 接口只暴露 page / list / detail / upsert / web-options（详见 AGENTS.md）。
 * <p>
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface McsRuleService {

    IPage<McsRuleDTO> page(PageReq pageReq);

    List<McsRuleDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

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
        String code;
        // 模糊查询用独立属性 + 映射真实列名
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        EnableEnum status;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<McsRule, Long>> orderByAsc;

        public QueryWrapper<McsRule> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, McsRule.class);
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
        McsRule rule;

        Set<McsRule.Feature> enableFeatures;
        Set<McsRule.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        McsRuleDTO rule;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class McsRuleDTO extends McsRule {
        public Set<McsRule.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(McsRule.Feature.values(), getFeature());
        }
    }
}
