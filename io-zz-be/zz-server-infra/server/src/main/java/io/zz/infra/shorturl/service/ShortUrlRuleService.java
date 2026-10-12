package io.zz.infra.shorturl.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.shorturl.entity.ShortUrlRule;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/**
 * 短链规则维护与查询。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface ShortUrlRuleService {

    IPage<ShortUrlRuleDTO> page(PageReq pageReq);

    List<ShortUrlRuleDTO> list(ListReq listReq);

    /**
     * 按规则编码查询（LoadingCache 缓存 code -> rule）：未命中回源 DB，不存在抛 ENTITY_NOT_FOUND。
     */
    ShortUrlRule getCachedByCode(String code);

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

        // 批量按 code IN 查询（assemble 关联规则用）
        @CriteriaField(field = "code", operator = Operator.IN)
        Set<String> codes;

        // 名称模糊查询：前端按名称搜索
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        String shortCodeHost;

        String originalHost;

        EnableEnum status;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<ShortUrlRule, Long>> orderByAsc;

        public QueryWrapper<ShortUrlRule> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, ShortUrlRule.class);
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
        ShortUrlRule shortUrlRule;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        ShortUrlRuleDTO shortUrlRule;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ShortUrlRuleDTO extends ShortUrlRule {
    }
}
