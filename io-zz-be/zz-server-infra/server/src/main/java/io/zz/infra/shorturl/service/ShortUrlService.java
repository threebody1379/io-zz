package io.zz.infra.shorturl.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.shorturl.ShortUrlApi;
import io.zz.infra.shorturl.entity.ShortUrl;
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
 * 短链记录维护与查询。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface ShortUrlService {

    IPage<ShortUrlDTO> page(PageReq pageReq);

    List<ShortUrlDTO> list(ListReq listReq);

    ShortUrlApi.GetResp get(ShortUrlApi.GetReq req, WebOperator operator);

    /**
     * 重定向解析：校验规则启用 / 时间窗口 / 访问上限后递增访问次数，返回还原后的长链 URL；不合法则抛 ENTITY_NOT_FOUND。
     */
    String resolveRedirect(String shortCode);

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

        // 按规则编码查询（关联 short_url_rule.code）
        String ruleCode;

        // 短链码精确查询（重定向解析走 EQ 即可）
        String shortCode;

        String path;

        // 访问次数等值查询（范围统计走 /stat）
        Long accessCount;

        // 是否拼接短链完整 URL（shortCodeHost + /r + shortCode）与还原长链 URL（originalHost + path）
        @CriteriaField(ignore = true)
        Boolean needUrl;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<ShortUrl, Long>> orderByAsc;

        public QueryWrapper<ShortUrl> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, ShortUrl.class);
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
        ShortUrl shortUrl;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        ShortUrlDTO shortUrl;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ShortUrlDTO extends ShortUrl {

        private String originalUrl;
        private String shortCodeUrl;
    }
}
