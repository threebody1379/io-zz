package io.zz.agent.rag.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.rag.entity.KnowledgeCollection.Distance;
import io.zz.agent.rag.entity.KnowledgeCollection;
import io.zz.agent.rag.service.KnowledgeCollectionService;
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
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 知识库 Collection。
 */
@RestController
@RequestMapping("/rag/knowledge/collection")
@RequiredArgsConstructor
public class KnowledgeCollectionController {
    private final KnowledgeCollectionService knowledgeCollectionService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("statuses", Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .collect(Collectors.toList()),
                "distances", Arrays.stream(Distance.values())
                .filter(d -> d != Distance.OTHER)
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<KnowledgeCollectionService.KnowledgeCollectionDTO> page(
            @RequestBody KnowledgeCollectionService.PageReq req) {
        return knowledgeCollectionService.page(req);
    }

    @PostMapping("/list")
    public List<KnowledgeCollectionService.KnowledgeCollectionDTO> list(
            @RequestBody KnowledgeCollectionService.ListReq req) {
        return knowledgeCollectionService.list(req);
    }

    @PostMapping("/detail")
    public KnowledgeCollectionService.KnowledgeCollectionDTO detail(
            @RequestBody KnowledgeCollectionService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedDocuments(true);
        return knowledgeCollectionService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public KnowledgeCollectionService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return knowledgeCollectionService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long knowledgeId;
        /**
         * 是否依据 knowledgeId 关联的数据源在向量库新建真实 collection；
         * true：按本记录的 name 作为真实 collection 名称调用 DataSourceProvider 建库；
         * false：前端选择复用向量库中已存在的 collection，会校验其确实存在。
         * 新增时必传
         */
        Boolean initCollection;
        String name;
        /**
         * 标签，直接传 JSON 数组
         */
        Set<String> tags;
        /**
         * 向量距离度量方式，取 Distance 枚举名（如 EUCLID / COSINE），initCollection=true 时必填
         */
        Distance distance;
        Integer embeddingDim;
        String description;
        EnableEnum status;

        public KnowledgeCollectionService.UpsertReq toReq(WebOperator operator) {
            return KnowledgeCollectionService.UpsertReq.builder()
                    .collection(KnowledgeCollection.builder()
                            .id(id)
                            .knowledgeId(knowledgeId)
                            .name(name)
                            .tags(tags)
                            .distance(distance)
                            .embeddingDim(embeddingDim)
                            .description(description)
                            .status(status)
                            .build())
                    .initCollection(initCollection)
                    .scene(id == null ? "新增Collection" : "更新Collection")
                    .operator(operator)
                    .build();
        }
    }
}
