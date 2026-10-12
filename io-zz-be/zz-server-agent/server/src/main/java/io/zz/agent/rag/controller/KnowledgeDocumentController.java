package io.zz.agent.rag.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.rag.entity.KnowledgeDocument;
import io.zz.agent.rag.event.inner.handler.AddDocumentHandler;
import io.zz.agent.rag.extraction.parser.model.ParseConfig;
import io.zz.agent.rag.extraction.parser.model.ParserType;
import io.zz.agent.rag.extraction.splitter.model.ChunkConfig;
import io.zz.agent.rag.extraction.splitter.model.ChunkStrategy;
import io.zz.agent.rag.service.KnowledgeDocumentService;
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
 * 知识库文档。
 */
@RestController
@RequestMapping("/rag/knowledge/document")
@RequiredArgsConstructor
public class KnowledgeDocumentController {
    private final KnowledgeDocumentService knowledgeDocumentService;
    /** 文档入库处理器：重新解析时直接复用其下载 → 解析 → 切片 → 向量化流程 */
    private final AddDocumentHandler addDocumentHandler;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of(
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "processingStatuses", Arrays.stream(KnowledgeDocument.ProcessingStatus.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<KnowledgeDocumentService.KnowledgeDocumentDTO> page(
            @RequestBody KnowledgeDocumentService.PageReq req) {
        return knowledgeDocumentService.page(req);
    }

    @PostMapping("/list")
    public List<KnowledgeDocumentService.KnowledgeDocumentDTO> list(
            @RequestBody KnowledgeDocumentService.ListReq req) {
        return knowledgeDocumentService.list(req);
    }

    @PostMapping("/detail")
    public KnowledgeDocumentService.KnowledgeDocumentDTO detail(@RequestBody KnowledgeDocumentService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return knowledgeDocumentService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public KnowledgeDocumentService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return knowledgeDocumentService.upsert(req.toReq(operator));
    }

    /**
     * 重新解析文档（仅处理失败 FAILED 的文档）
     * @description 直接由 AddDocumentHandler 完成校验 + 重新执行下载 → 解析 → 切片 → 向量化写入 Collection，
     * 同步返回文档的最新处理状态（PROCESSED / FAILED）
     */
    @PostMapping("/reprocess")
    public KnowledgeDocumentService.KnowledgeDocumentDTO reprocess(@RequestBody ReprocessReq req) {
        return addDocumentHandler.reprocess(req.getId());
    }

    /** 重新解析请求体 */
    @Data
    static class ReprocessReq {
        Long id;
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long knowledgeId;
        Long knowledgeCollectionId;
        String title;
        String fileUrl;
        String rawContent;
        EnableEnum status;
        /** 解析器类型：TIKA / DOCLING */
        ParserType parserType;
        /** 分片策略 */
        ChunkStrategy chunkStrategy;
        /** 解析参数（Docling 远端地址 / apiKey / OCR / 超时等） */
        ParseConfig parseConfig;
        /** 分片参数（片长 / 重叠） */
        ChunkConfig chunkConfig;

        public KnowledgeDocumentService.UpsertReq toReq(WebOperator operator) {
            return KnowledgeDocumentService.UpsertReq.builder()
                    .document(KnowledgeDocument.builder()
                            .id(id)
                            .knowledgeId(knowledgeId)
                            .knowledgeCollectionId(knowledgeCollectionId)
                            .title(title)
                            .fileUrl(fileUrl)
                            .rawContent(rawContent)
                            .parserType(parserType)
                            .chunkStrategy(chunkStrategy)
                            .parseConfig(parseConfig)
                            .chunkConfig(chunkConfig)
                            .status(status)
                            .build())
                    .scene(id == null ? "新增文档" : "更新文档")
                    .operator(operator)
                    .build();
        }
    }
}
