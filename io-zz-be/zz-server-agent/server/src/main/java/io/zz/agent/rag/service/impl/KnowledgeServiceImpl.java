package io.zz.agent.rag.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.rag.dao.KnowledgeCollectionMapper;
import io.zz.agent.rag.dao.KnowledgeDataSourceMapper;
import io.zz.agent.rag.dao.KnowledgeDocumentMapper;
import io.zz.agent.rag.dao.KnowledgeMapper;
import io.zz.agent.rag.entity.Knowledge;
import io.zz.agent.rag.entity.KnowledgeCollection;
import io.zz.agent.rag.entity.KnowledgeDataSource;
import io.zz.agent.rag.entity.KnowledgeDocument;
import io.zz.agent.rag.event.inner.RagEventCode;
import io.zz.agent.rag.event.inner.payload.KnowledgeUpsertedPayload;
import io.zz.agent.rag.service.KnowledgeDataSourceService;
import io.zz.agent.rag.service.KnowledgeService;
import io.zz.agent.rag.service.RagBeanConverter;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeServiceImpl extends ServiceImpl<KnowledgeMapper, Knowledge> implements KnowledgeService {

    private final EventProducer eventProducer;
    private final RagBeanConverter beanConverter;
    private final KnowledgeDataSourceMapper knowledgeDataSourceMapper;
    private final KnowledgeCollectionMapper knowledgeCollectionMapper;
    private final KnowledgeDocumentMapper knowledgeDocumentMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Knowledge knowledge = req.getKnowledge();
        Zssert.checkNonNull(knowledge, "知识库不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        KnowledgeDTO exist = Optional.ofNullable(knowledge.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        boolean isChanged;
        if (knowledge.getId() == null) {
            Zssert.checkStringNotEmpty(knowledge.getName(), ResultCode.INVALID_PARAMS, "知识库名称不能为空");
            // 编码不传由服务端生成（唯一性由 knowledge_code 唯一键兜底）
            if (knowledge.getCode() == null || knowledge.getCode().isBlank()) {
                knowledge.setCode(UUIDBuilder.generateShortUuid());
            }
            Zssert.check(count(Wrappers.<Knowledge>lambdaQuery()
                            .eq(Knowledge::getCode, knowledge.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "知识库编码[{}]已存在", knowledge.getCode());
            checkDataSource(knowledge.getKnowledgeDataSourceId());
            if (knowledge.getStatus() == null) {
                knowledge.setStatus(EnableEnum.ENABLE);
            }
            knowledge.setCreator(req.getOperator().getOperatorName());
            knowledge.setCreatorId(req.getOperator().getOperatorId());
            knowledge.setModifier(req.getOperator().getOperatorName());
            knowledge.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(knowledge);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(knowledge, "id");
            if (knowledge.getKnowledgeDataSourceId() != null) {
                checkDataSource(knowledge.getKnowledgeDataSourceId());
            }
            knowledge.setModifier(req.getOperator().getOperatorName());
            knowledge.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(knowledge);
        }

        KnowledgeDTO upserted = list(ListReq.builder().id(knowledge.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(RagEventCode.KNOWLEDGE_UPSERTED,
                    KnowledgeUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .knowledge(upserted)
                .build();
    }

    @Override
    public IPage<KnowledgeDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Knowledge> wrapper = req.toQueryWrapper();
        IPage<Knowledge> page = page(PageConverter.toMybatis(req, Knowledge.class), wrapper);

        IPage<KnowledgeDTO> res = page.convert(beanConverter::fromKnowledge);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<KnowledgeDTO> list(ListReq req) {
        QueryWrapper<Knowledge> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<KnowledgeDTO> list = list(wrapper).stream()
                .map(beanConverter::fromKnowledge)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 校验向量数据源存在，避免关联到脏数据。
     */
    private void checkDataSource(Long knowledgeDataSourceId) {
        if (knowledgeDataSourceId == null) {
            return;
        }
        Zssert.checkNonNull(knowledgeDataSourceMapper.selectById(knowledgeDataSourceId),
                ResultCode.INVALID_PARAMS, "向量数据源不存在");
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<KnowledgeDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> knowledgeIds = records.stream().map(Knowledge::getId).collect(Collectors.toSet());

        if (BooleanUtils.isTrue(req.getNeedCollections())) {
            Map<Long, List<KnowledgeCollection>> collections = knowledgeCollectionMapper
                    .selectList(Wrappers.<KnowledgeCollection>lambdaQuery()
                            .in(KnowledgeCollection::getKnowledgeId, knowledgeIds)
                            .last("limit 10000")
                            .orderByAsc(KnowledgeCollection::getId))
                    .stream()
                    .collect(Collectors.groupingBy(KnowledgeCollection::getKnowledgeId));
            records.forEach(e -> e.setCollections(collections.getOrDefault(e.getId(), List.of()).stream()
                    .map(beanConverter::fromKnowledgeCollection)
                    .collect(Collectors.toList())));
        }

        if (BooleanUtils.isTrue(req.getNeedDocuments())) {
            Map<Long, List<KnowledgeDocument>> documents = knowledgeDocumentMapper
                    .selectList(Wrappers.<KnowledgeDocument>lambdaQuery()
                            .in(KnowledgeDocument::getKnowledgeId, knowledgeIds)
                            .last("limit 10000")
                            .orderByAsc(KnowledgeDocument::getId))
                    .stream()
                    .collect(Collectors.groupingBy(KnowledgeDocument::getKnowledgeId));
            records.forEach(e -> e.setDocuments(documents.getOrDefault(e.getId(), List.of()).stream()
                    .map(beanConverter::fromKnowledgeDocument)
                    .collect(Collectors.toList())));
        }

        if (BooleanUtils.isTrue(req.getNeedDatasource())) {
            Set<Long> dataSourceIds = records.stream()
                    .map(Knowledge::getKnowledgeDataSourceId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Map<Long, KnowledgeDataSourceService.KnowledgeDataSourceDTO> dataSources = CollectionUtils.isEmpty(dataSourceIds)
                    ? Map.of()
                    : knowledgeDataSourceMapper.selectList(Wrappers.<KnowledgeDataSource>lambdaQuery()
                            .in(KnowledgeDataSource::getId, dataSourceIds)
                            .last("limit 10000"))
                    .stream()
                    .map(beanConverter::fromKnowledgeDataSource)
                    .collect(Collectors.toMap(KnowledgeDataSource::getId, dataSource -> dataSource, (a, b) -> a));
            records.forEach(e -> e.setDatasource(dataSources.get(e.getKnowledgeDataSourceId())));
        }
    }
}
