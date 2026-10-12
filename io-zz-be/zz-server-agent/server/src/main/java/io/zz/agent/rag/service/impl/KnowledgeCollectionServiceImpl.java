package io.zz.agent.rag.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.rag.dao.KnowledgeCollectionMapper;
import io.zz.agent.rag.dao.KnowledgeDocumentMapper;
import io.zz.agent.rag.dao.KnowledgeMapper;
import io.zz.agent.rag.dao.KnowledgeDataSourceMapper;
import io.zz.agent.rag.datasource.CollectionDetail;
import io.zz.agent.rag.datasource.DataSourceProvider;
import io.zz.agent.rag.datasource.DataSourceProvider.CreateCollectionParam;
import io.zz.agent.rag.datasource.DataSourceService;
import io.zz.agent.rag.entity.Knowledge;
import io.zz.agent.rag.entity.KnowledgeCollection;
import io.zz.agent.rag.entity.KnowledgeDataSource;
import io.zz.agent.rag.entity.KnowledgeDocument;
import io.zz.agent.rag.event.inner.RagEventCode;
import io.zz.agent.rag.event.inner.payload.KnowledgeCollectionUpsertedPayload;
import io.zz.agent.rag.service.KnowledgeCollectionService;
import io.zz.agent.rag.service.RagBeanConverter;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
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
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeCollectionServiceImpl extends ServiceImpl<KnowledgeCollectionMapper, KnowledgeCollection>
        implements KnowledgeCollectionService {

    /**
     * 真实向量 collection 名称（取 Collection.name）须符合 Qdrant 命名规则：字母/数字/下划线/连字符，长度 1-255
     */
    private static final Pattern COLLECTION_NAME_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,255}$");

    private final EventProducer eventProducer;
    private final RagBeanConverter beanConverter;
    private final KnowledgeMapper knowledgeMapper;
    private final KnowledgeDocumentMapper knowledgeDocumentMapper;
    private final DataSourceService dataSourceService;
    private final KnowledgeDataSourceMapper knowledgeDataSourceMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        KnowledgeCollection collection = req.getCollection();
        Zssert.checkNonNull(collection, "Collection不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(collection.getKnowledgeId(), "知识库不能为空");
        Knowledge knowledge = knowledgeMapper.selectById(collection.getKnowledgeId());
        Zssert.checkNonNull(knowledge, ResultCode.INVALID_PARAMS, "知识库不存在");

        KnowledgeCollectionDTO exist = Optional.ofNullable(collection.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (exist != null) {
            // 子表外键不可改
            Zssert.check(Objects.equals(exist.getKnowledgeId(), collection.getKnowledgeId()),
                    ResultCode.INVALID_PARAMS, "所属知识库不能修改");
        }

        boolean isChanged;
        if (collection.getId() == null) {
            Zssert.checkStringNotEmpty(collection.getName(), ResultCode.INVALID_PARAMS, "Collection名称不能为空");
            if (collection.getStatus() == null) {
                collection.setStatus(EnableEnum.ENABLE);
            }
            // 冗余写入所属向量数据源 id，供同一数据源下 name 唯一约束及后续检索直接定位数据源
            collection.setKnowledgeDataSourceId(knowledge.getKnowledgeDataSourceId());
            collection.setCreator(req.getOperator().getOperatorName());
            collection.setCreatorId(req.getOperator().getOperatorId());
            collection.setModifier(req.getOperator().getOperatorName());
            collection.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            // 先落库；建库/校验失败由事务回滚清除本行。真实向量 collection 名称取本记录的 name
            save(collection);
            // initCollection=true：按本记录 name/distance/embeddingDim 在向量库新建 collection；
            // 否则：校验所选已有真实 collection 存在，并以向量库真实元信息回填 distance/embeddingDim
            syncVectorCollection(collection, Boolean.TRUE.equals(req.getInitCollection()));
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(collection, "id");
            collection.setModifier(req.getOperator().getOperatorName());
            collection.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(collection);
        }

        KnowledgeCollectionDTO upserted = list(ListReq.builder().id(collection.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(RagEventCode.KNOWLEDGE_COLLECTION_UPSERTED,
                    KnowledgeCollectionUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .collection(upserted)
                .build();
    }

    @Override
    public IPage<KnowledgeCollectionDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<KnowledgeCollection> wrapper = req.toQueryWrapper();
        IPage<KnowledgeCollection> page = page(PageConverter.toMybatis(req, KnowledgeCollection.class), wrapper);

        IPage<KnowledgeCollectionDTO> res = page.convert(beanConverter::fromKnowledgeCollection);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<KnowledgeCollectionDTO> list(ListReq req) {
        QueryWrapper<KnowledgeCollection> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<KnowledgeCollectionDTO> list = list(wrapper).stream()
                .map(beanConverter::fromKnowledgeCollection)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<KnowledgeCollectionDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !BooleanUtils.isTrue(req.getNeedDocuments())) {
            return;
        }
        Set<Long> collectionIds = records.stream().map(KnowledgeCollection::getId).collect(Collectors.toSet());
        Map<Long, List<KnowledgeDocument>> documents = knowledgeDocumentMapper
                .selectList(Wrappers.<KnowledgeDocument>lambdaQuery()
                        .in(KnowledgeDocument::getKnowledgeCollectionId, collectionIds)
                        .last("limit 10000")
                        .orderByAsc(KnowledgeDocument::getId))
                .stream()
                .collect(Collectors.groupingBy(KnowledgeDocument::getKnowledgeCollectionId));
        records.forEach(e -> e.setDocuments(documents.getOrDefault(e.getId(), List.of()).stream()
                .map(beanConverter::fromKnowledgeDocument)
                .collect(Collectors.toList())));
    }

    /**
     * 落库后同步向量库：按 {@code initCollection} 决定新建或复用已有真实 collection。
     * <ul>
     *   <li>{@code true}：按本记录的 name/distance/embeddingDim 在向量库新建 collection；</li>
     *   <li>{@code false}：校验所选真实 collection 在向量库中存在，并以向量库真实元信息回填 distance/embeddingDim。</li>
     * </ul>
     *
     * @param collection     已落库的 Collection（name 已就绪）
     * @param initCollection 是否新建（取 {@code UpsertReq.initCollection}）
     */
    private void syncVectorCollection(KnowledgeCollection collection, boolean initCollection) {
        // 名称须符合向量库命名规则
        Zssert.checkStringNotEmpty(collection.getName(), ResultCode.INVALID_PARAMS, "Collection名称不能为空");
        Zssert.checkStringMatch(collection.getName(), COLLECTION_NAME_PATTERN,
                "Collection名称仅允许字母、数字、下划线、连字符，长度 1-255（须符合向量库命名规则）");
        // 按冗余字段 knowledgeDataSourceId 解析数据源 provider
        Zssert.checkNonNull(collection.getKnowledgeDataSourceId(),
                ResultCode.INVALID_PARAMS, "Collection未关联向量数据源");
        KnowledgeDataSource dataSource = knowledgeDataSourceMapper
                .selectById(collection.getKnowledgeDataSourceId());
        Zssert.checkNonNull(dataSource, ResultCode.INVALID_PARAMS, "知识库未关联向量数据源");
        DataSourceProvider provider = dataSourceService.getProvider(dataSource.getCode());

        if (initCollection) {
            Zssert.checkNonNull(collection.getEmbeddingDim(),
                    ResultCode.INVALID_PARAMS, "initCollection=true时embeddingDim不能为空");
            Zssert.checkNonNull(collection.getDistance(),
                    ResultCode.INVALID_PARAMS, "initCollection=true时distance不能为空");
            provider.createCollection(CreateCollectionParam.builder()
                    .collectionName(collection.getName())
                    .dimension(collection.getEmbeddingDim())
                    .distance(collection.getDistance())
                    .build());
        } else {
            Zssert.check(provider.listCollections().contains(collection.getName()),
                    ResultCode.INVALID_PARAMS, "所选 Collection[{}] 在向量数据源中不存在", collection.getName());
            // 复用已有 collection：以向量库真实元信息回填距离/维度，保证存储与向量库一致
            CollectionDetail detail = provider.getCollectionDetail(collection.getName());
            collection.setDistance(detail.getDistance());
            if (collection.getEmbeddingDim() == null) {
                collection.setEmbeddingDim(detail.getEmbeddingDim());
            }
            updateById(collection);
        }
    }
}
