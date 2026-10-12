package io.zz.agent.rag.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.rag.datasource.CollectionDetail;
import io.zz.agent.rag.datasource.DataSourceService;
import io.zz.agent.rag.entity.KnowledgeDataSource;
import io.zz.agent.rag.service.KnowledgeDataSourceService;
import io.zz.support.common.enums.EnableEnum;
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
import java.util.stream.Collectors;

/**
 * 向量数据源。
 */
@RestController
@RequestMapping("/rag/knowledge/data-source")
@RequiredArgsConstructor
public class KnowledgeDataSourceController {
    private final KnowledgeDataSourceService knowledgeDataSourceService;
    private final DataSourceService dataSourceService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("types", Arrays.stream(KnowledgeDataSource.Type.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<KnowledgeDataSourceService.KnowledgeDataSourceDTO> page(
            @RequestBody KnowledgeDataSourceService.PageReq req) {
        return knowledgeDataSourceService.page(req);
    }

    @PostMapping("/list")
    public List<KnowledgeDataSourceService.KnowledgeDataSourceDTO> list(
            @RequestBody KnowledgeDataSourceService.ListReq req) {
        return knowledgeDataSourceService.list(req);
    }

    @PostMapping("/detail")
    public KnowledgeDataSourceService.KnowledgeDataSourceDTO detail(
            @RequestBody KnowledgeDataSourceService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return knowledgeDataSourceService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public KnowledgeDataSourceService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return knowledgeDataSourceService.upsert(req.toReq(operator));
    }

    @PostMapping("/collections")
    public List<String> collections(@RequestBody CollectionsReq req) {
        Zssert.checkStringNotEmpty(req.getCode(), "数据源编码不能为空");
        return dataSourceService.getProvider(req.getCode()).listCollections();
    }

    @PostMapping("/collection/detail")
    public CollectionDetail collectionDetail(@RequestBody CollectionDetailReq req) {
        Zssert.checkStringNotEmpty(req.getCode(), "数据源编码不能为空");
        return dataSourceService.getProvider(req.getCode()).getCollectionDetail(req.getCollectionName());
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        KnowledgeDataSource.Type type;
        String url;
        String username;
        /**
         * 访问密码或 apiKey，密文落库
         */
        String password;
        EnableEnum status;

        public KnowledgeDataSourceService.UpsertReq toReq(WebOperator operator) {
            return KnowledgeDataSourceService.UpsertReq.builder()
                    .dataSource(KnowledgeDataSource.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .type(type)
                            .url(url)
                            .username(username)
                            .password(password)
                            .status(status)
                            .build())
                    .scene(id == null ? "新增向量数据源" : "更新向量数据源")
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class CollectionsReq {
        String code;
    }

    @Data
    static class CollectionDetailReq {
        String code;
        String collectionName;
    }
}
