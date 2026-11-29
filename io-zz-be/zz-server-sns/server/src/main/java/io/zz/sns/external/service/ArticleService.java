package io.zz.sns.external.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.Article;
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
 * SNS 文章：本地草稿 CRUD + 平台发布。
 * <p>
 * 身份与发布结果由服务端维护：platform 从所属账号推导，platformArticleId / publishTime /
 * publishError / status 只由发布流程回写，前端 upsert 不接受这些字段。
 */
public interface ArticleService {

    IPage<ArticleDTO> page(PageReq req);

    List<ArticleDTO> list(ListReq req);

    UpsertDTO upsert(UpsertReq req);

    /** 发布草稿：平台调用失败不抛异常，落 PUBLISH_FAILED 与脱敏错误并返回最新文章 */
    ArticleDTO publish(PublishReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        /** 按账号收口 */
        Long accountId;

        Account.Platform platform;

        Article.ContentType contentType;

        Article.ArticleStatus status;

        String platformArticleId;

        @CriteriaField(field = "title", operator = Operator.LIKE)
        String titleLike;

        @CriteriaField(ignore = true)
        Integer limitSize;

        public QueryWrapper<Article> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Article.class);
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
        Article article;
        /** 需要显式置空的实体属性名，仅 content / ext 可空 */
        List<String> updateNullFields;
        /** 由 Controller 从登录上下文注入 */
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        ArticleDTO article;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class PublishReq {
        Long id;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ArticleDTO extends Article {
        /** 所属账号展示名，由 list / page 批量装配 */
        private String accountName;
    }
}
