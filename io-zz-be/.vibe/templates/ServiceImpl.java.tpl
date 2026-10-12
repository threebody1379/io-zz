package io.zz.infra.xxx.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.xxx.dao.XxxItemMapper;
import io.zz.infra.xxx.dao.XxxMapper;
import io.zz.infra.xxx.entity.Xxx;
import io.zz.infra.xxx.entity.XxxItem;
import io.zz.infra.xxx.event.inner.XxxEventCode;
import io.zz.infra.xxx.event.inner.payload.XxxUpsertedPayload;
import io.zz.infra.xxx.service.BeanConverter;
import io.zz.infra.xxx.service.XxxService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class XxxServiceImpl extends ServiceImpl<XxxMapper, Xxx> implements XxxService {

    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;
    private final XxxItemMapper xxxItemMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Xxx xxx = req.getXxx();
        Zssert.checkNonNull(xxx, "XXX不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于特性位叠加与事件 oldValue
        XxxDTO exist = Optional.ofNullable(xxx.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Xxx::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            xxx.setFeature(feature);
        }

        boolean isChanged;
        if (xxx.getId() == null) {
            xxx.setCreator(req.getOperator().getOperatorName());
            xxx.setCreatorId(req.getOperator().getOperatorId());
            xxx.setModifier(req.getOperator().getOperatorName());
            xxx.setModifierId(req.getOperator().getOperatorId());
            if (xxx.getOrgId() == null) {
                xxx.setOrgId(req.getOperator().getOperatorOrgId());
                xxx.setOrgName(req.getOperator().getOperatorOrgName());
            }
            isChanged = true;
            save(xxx);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(xxx, "id");
            xxx.setModifier(req.getOperator().getOperatorName());
            xxx.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(xxx);
        }

        // 子表：新增/更新分两批批量提交，必须在主表落库之后（需要 xxx.getId()）
        if (!CollectionUtils.isEmpty(req.getItems())) {
            List<XxxItem> inserts = req.getItems().stream().filter(p -> p.getId() == null)
                    .map(e -> e.toBuilder()
                            .creator(req.getOperator().getOperatorName())
                            .creatorId(req.getOperator().getOperatorId())
                            .modifier(req.getOperator().getOperatorName())
                            .modifierId(req.getOperator().getOperatorId())
                            .xxxId(xxx.getId())
                            .build())
                    .collect(Collectors.toList());

            if (!CollectionUtils.isEmpty(inserts)) {
                xxxItemMapper.insert(inserts);
                isChanged = true;
            }

            List<XxxItem> updates = req.getItems().stream().filter(p -> p.getId() != null)
                    .map(e -> {
                        Zssert.check(e.getXxxId() == null, ResultCode.INVALID_PARAMS, "XxxId不能修改");
                        return e.toBuilder()
                                .modifier(req.getOperator().getOperatorName())
                                .modifierId(req.getOperator().getOperatorId())
                                .build();
                    })
                    .collect(Collectors.toList());

            if (!CollectionUtils.isEmpty(updates)) {
                xxxItemMapper.updateById(updates);
                isChanged = true;
            }
        }

        XxxDTO upserted = list(ListReq.builder().id(xxx.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(XxxEventCode.XXX_UPSERTED,
                    XxxUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .xxx(upserted)
                .build();
    }

    @Override
    public IPage<XxxDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Xxx> wrapper = req.toQueryWrapper();
        IPage<Xxx> page = page(PageConverter.toMybatis(req, Xxx.class), wrapper);

        IPage<XxxDTO> res = page.convert(beanConverter::fromXxx);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<XxxDTO> list(ListReq req) {
        QueryWrapper<Xxx> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<XxxDTO> list = list(wrapper).stream()
                .map(beanConverter::fromXxx)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Xxx.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<XxxDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> xxxIds = records.stream().map(Xxx::getId).collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedItems())) {
            Map<Long, List<XxxItem>> items = xxxItemMapper.selectList(Wrappers.<XxxItem>lambdaQuery()
                            .in(XxxItem::getXxxId, xxxIds)
                            .last("limit 10000")
                            .orderByAsc(XxxItem::getId)).stream()
                    .collect(Collectors.groupingBy(XxxItem::getXxxId));
            records.forEach(e -> e.setItems(items.get(e.getId())));
        }
    }
}
