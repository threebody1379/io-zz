package io.zz.sns.external.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.Article;
import io.zz.sns.external.service.ArticleService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * SNS 文章接口：草稿 CRUD + 平台发布；服务内路径 /article/**，网关前缀 /sns/**。
 * 操作人由 WebOperatorResolver 注入，不放进请求体。
 */
@RestController
@RequestMapping("/article")
@RequiredArgsConstructor
public class ArticleController {
    private final ArticleService articleService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> contentTypes = Arrays.stream(Article.ContentType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> statuses = Arrays.stream(Article.ArticleStatus.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("contentTypes", contentTypes, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<ArticleService.ArticleDTO> page(@RequestBody ArticleService.PageReq req) {
        return articleService.page(req);
    }

    @PostMapping("/list")
    public List<ArticleService.ArticleDTO> list(@RequestBody ArticleService.ListReq req) {
        return articleService.list(req);
    }

    @PostMapping("/detail")
    public ArticleService.ArticleDTO detail(@RequestBody ArticleService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return articleService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public ArticleService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return articleService.upsert(req.toReq(operator));
    }

    @PostMapping("/publish")
    public ArticleService.ArticleDTO publish(@RequestBody PublishReq req, WebOperator operator) {
        return articleService.publish(req.toReq(operator));
    }

    /** 平台文章 ID / 发布时间 / 发布状态由服务端维护，不接受前端写入 */
    @Data
    static class UpsertReq {
        Long id;
        Long accountId;
        Account.Platform platform;
        Article.ContentType contentType;
        String title;
        String content;
        String coverUrl;
        Map<String, Object> ext;
        /** 需要显式置空的实体属性名，仅 content / ext 可用 */
        List<String> updateNullFields;

        public ArticleService.UpsertReq toReq(WebOperator operator) {
            return ArticleService.UpsertReq.builder()
                    .article(Article.builder()
                            .id(id)
                            .accountId(accountId)
                            .platform(platform)
                            .contentType(contentType)
                            .title(title)
                            .content(content)
                            .coverUrl(coverUrl)
                            .ext(ext)
                            .build())
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class PublishReq {
        Long id;

        public ArticleService.PublishReq toReq(WebOperator operator) {
            return ArticleService.PublishReq.builder().id(id).operator(operator).build();
        }
    }
}
