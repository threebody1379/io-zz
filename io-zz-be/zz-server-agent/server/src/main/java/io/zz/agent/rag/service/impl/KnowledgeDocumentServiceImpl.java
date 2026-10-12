package io.zz.agent.rag.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.rag.dao.KnowledgeCollectionMapper;
import io.zz.agent.rag.dao.KnowledgeDocumentMapper;
import io.zz.agent.rag.dao.KnowledgeMapper;
import io.zz.agent.rag.entity.KnowledgeCollection;
import io.zz.agent.rag.entity.KnowledgeDocument;
import io.zz.agent.rag.event.inner.RagEventCode;
import io.zz.agent.rag.event.inner.payload.KnowledgeDocumentUpsertedPayload;
import io.zz.agent.rag.service.KnowledgeDocumentService;
import io.zz.agent.rag.service.RagBeanConverter;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeDocumentServiceImpl extends ServiceImpl<KnowledgeDocumentMapper, KnowledgeDocument>
        implements KnowledgeDocumentService {

    private final EventProducer eventProducer;
    private final RagBeanConverter beanConverter;
    private final KnowledgeMapper knowledgeMapper;
    private final KnowledgeCollectionMapper knowledgeCollectionMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        KnowledgeDocument document = req.getDocument();
        Zssert.checkNonNull(document, "文档不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(document.getKnowledgeId(), "知识库不能为空");
        Zssert.checkNonNull(knowledgeMapper.selectById(document.getKnowledgeId()),
                ResultCode.INVALID_PARAMS, "知识库不存在");

        KnowledgeDocumentDTO exist = Optional.ofNullable(document.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (exist != null) {
            // 子表外键不可改
            Zssert.check(Objects.equals(exist.getKnowledgeId(), document.getKnowledgeId()),
                    ResultCode.INVALID_PARAMS, "所属知识库不能修改");
        }

        boolean isChanged;
        if (document.getId() == null) {
            Zssert.checkStringNotEmpty(document.getTitle(), ResultCode.INVALID_PARAMS, "文档标题不能为空");
            // 校验 Collection 存在且属于该知识库
            checkCollection(document.getKnowledgeId(), document.getKnowledgeCollectionId());
            if (document.getStatus() == null) {
                document.setStatus(EnableEnum.ENABLE);
            }
            // 新建文档默认进入「待处理」，交由 AddDocumentHandler 异步解析并写入 Collection
            if (document.getProcessingStatus() == null) {
                document.setProcessingStatus(KnowledgeDocument.ProcessingStatus.PENDING);
            }
            document.setCreator(req.getOperator().getOperatorName());
            document.setCreatorId(req.getOperator().getOperatorId());
            document.setModifier(req.getOperator().getOperatorName());
            document.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(document);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(document, "id");
            if (document.getKnowledgeCollectionId() != null) {
                checkCollection(document.getKnowledgeId(), document.getKnowledgeCollectionId());
            }
            document.setModifier(req.getOperator().getOperatorName());
            document.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(document);
        }

        KnowledgeDocumentDTO upserted = list(ListReq.builder().id(document.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(RagEventCode.KNOWLEDGE_DOCUMENT_UPSERTED,
                    KnowledgeDocumentUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .document(upserted)
                .build();
    }

    @Override
    public IPage<KnowledgeDocumentDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<KnowledgeDocument> wrapper = req.toQueryWrapper();
        IPage<KnowledgeDocument> page = page(PageConverter.toMybatis(req, KnowledgeDocument.class), wrapper);
        return page.convert(beanConverter::fromKnowledgeDocument);
    }

    @Override
    public List<KnowledgeDocumentDTO> list(ListReq req) {
        QueryWrapper<KnowledgeDocument> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromKnowledgeDocument)
                .collect(Collectors.toList());
    }

    /**
     * 校验 Collection 存在且属于当前知识库，避免挂到别的知识库下。
     */
    private void checkCollection(Long knowledgeId, Long knowledgeCollectionId) {
        if (knowledgeCollectionId == null) {
            return;
        }
        KnowledgeCollection collection = knowledgeCollectionMapper.selectById(knowledgeCollectionId);
        Zssert.checkNonNull(collection, ResultCode.INVALID_PARAMS, "Collection不存在");
        Zssert.check(Objects.equals(collection.getKnowledgeId(), knowledgeId),
                ResultCode.INVALID_PARAMS, "Collection不属于该知识库");
    }
}
