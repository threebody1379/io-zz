package io.zz.agent.rag.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.rag.dao.KnowledgeDataSourceMapper;
import io.zz.agent.rag.entity.KnowledgeDataSource;
import io.zz.agent.rag.event.inner.RagEventCode;
import io.zz.agent.rag.event.inner.payload.KnowledgeDataSourceUpsertedPayload;
import io.zz.agent.rag.service.KnowledgeDataSourceService;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeDataSourceServiceImpl extends ServiceImpl<KnowledgeDataSourceMapper, KnowledgeDataSource>
        implements KnowledgeDataSourceService {

    private final EventProducer eventProducer;
    private final RagBeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        KnowledgeDataSource dataSource = req.getDataSource();
        Zssert.checkNonNull(dataSource, "向量数据源不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        KnowledgeDataSourceDTO exist = Optional.ofNullable(dataSource.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        boolean isChanged;
        if (dataSource.getId() == null) {
            Zssert.checkStringNotEmpty(dataSource.getName(), ResultCode.INVALID_PARAMS, "数据源名称不能为空");
            Zssert.checkNonNull(dataSource.getType(), "数据源类型不能为空");
            if (dataSource.getCode() == null || dataSource.getCode().isBlank()) {
                dataSource.setCode(UUIDBuilder.generateShortUuid());
            }
            Zssert.check(count(Wrappers.<KnowledgeDataSource>lambdaQuery()
                            .eq(KnowledgeDataSource::getCode, dataSource.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "数据源编码[{}]已存在", dataSource.getCode());
            if (dataSource.getStatus() == null) {
                dataSource.setStatus(EnableEnum.ENABLE);
            }
            dataSource.setCreator(req.getOperator().getOperatorName());
            dataSource.setCreatorId(req.getOperator().getOperatorId());
            dataSource.setModifier(req.getOperator().getOperatorName());
            dataSource.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(dataSource);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(dataSource, "id");
            dataSource.setModifier(req.getOperator().getOperatorName());
            dataSource.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(dataSource);
        }

        KnowledgeDataSourceDTO upserted = list(ListReq.builder().id(dataSource.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(RagEventCode.KNOWLEDGE_DATA_SOURCE_UPSERTED,
                    KnowledgeDataSourceUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .dataSource(upserted)
                .build();
    }

    @Override
    public IPage<KnowledgeDataSourceDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<KnowledgeDataSource> wrapper = req.toQueryWrapper();
        IPage<KnowledgeDataSource> page = page(PageConverter.toMybatis(req, KnowledgeDataSource.class), wrapper);
        return page.convert(beanConverter::fromKnowledgeDataSource);
    }

    @Override
    public List<KnowledgeDataSourceDTO> list(ListReq req) {
        QueryWrapper<KnowledgeDataSource> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromKnowledgeDataSource)
                .collect(Collectors.toList());
    }
}
