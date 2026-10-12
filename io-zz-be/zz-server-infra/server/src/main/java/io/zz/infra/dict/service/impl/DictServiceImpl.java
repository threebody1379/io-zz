package io.zz.infra.dict.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.dict.dao.DictMapper;
import io.zz.infra.dict.dao.DictValueMapper;
import io.zz.infra.dict.entity.Dict;
import io.zz.infra.dict.entity.DictValue;
import io.zz.infra.dict.event.inner.DictEventCode;
import io.zz.infra.dict.event.inner.payload.DictUpsertedPayload;
import io.zz.infra.dict.service.DictBeanConverter;
import io.zz.infra.dict.service.DictService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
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
public class DictServiceImpl extends ServiceImpl<DictMapper, Dict> implements DictService {

    private final EventProducer eventProducer;
    private final DictBeanConverter dictBeanConverter;
    private final DictValueMapper dictValueMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Dict dict = req.getDict();
        Zssert.checkNonNull(dict, "字典不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于事件 oldValue
        DictDTO exist = Optional.ofNullable(dict.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        // 字典编码全局唯一（新增或修改 code 时校验，排除自身）
        if (StringUtils.isNotBlank(dict.getCode())) {
            long cnt = count(Wrappers.<Dict>lambdaQuery()
                    .eq(Dict::getCode, dict.getCode())
                    .ne(dict.getId() != null, Dict::getId, dict.getId()));
            Zssert.isTrue(cnt == 0, ResultCode.INVALID_PARAMS, "字典编码已存在");
        }

        boolean isChanged;
        if (dict.getId() == null) {
            Zssert.checkStringNotEmpty(dict.getCode(), "字典编码不能为空");
            Zssert.checkStringNotEmpty(dict.getName(), "字典名称不能为空");
            Zssert.checkNonNull(dict.getType(), "结构类型不能为空");
            if (dict.getStatus() == null) {
                dict.setStatus(EnableEnum.ENABLE);
            }
            // 水位由取值变更驱动（见 DictValueServiceImpl），新增字典从 0 开始，忽略调用方传入
            dict.setWatermark(0L);

            dict.setCreator(req.getOperator().getOperatorName());
            dict.setCreatorId(req.getOperator().getOperatorId());
            dict.setModifier(req.getOperator().getOperatorName());
            dict.setModifierId(req.getOperator().getOperatorId());

            isChanged = true;
            save(dict);
        } else {
            Zssert.check(exist != null, ResultCode.ENTITY_NOT_FOUND, "字典不存在");
            // 结构类型决定取值的组织方式，已有取值时不许改，避免层级关系错乱
            if (dict.getType() != null && dict.getType() != exist.getType()) {
                long valueCnt = dictValueMapper.selectCount(Wrappers.<DictValue>lambdaQuery()
                        .eq(DictValue::getDictId, dict.getId())
                        .last("limit 1"));
                Zssert.isTrue(valueCnt == 0, ResultCode.INVALID_PARAMS, "字典下已有取值，不能修改结构类型");
            }

            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(dict, "id");
            dict.setModifier(req.getOperator().getOperatorName());
            dict.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(dict);
        }

        DictDTO upserted = list(ListReq.builder().id(dict.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(DictEventCode.DICT_UPSERTED,
                    DictUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .dict(upserted)
                .build();
    }

    @Override
    public IPage<DictDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Dict> wrapper = req.toQueryWrapper();
        IPage<Dict> page = page(PageConverter.toMybatis(req, Dict.class), wrapper);

        IPage<DictDTO> res = page.convert(dictBeanConverter::fromDict);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<DictDTO> list(ListReq req) {
        QueryWrapper<Dict> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<DictDTO> list = list(wrapper).stream()
                .map(dictBeanConverter::fromDict)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<DictDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> dictIds = records.stream().map(Dict::getId).collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedValues())) {
            Map<Long, List<DictValue>> values = dictValueMapper.selectList(Wrappers.<DictValue>lambdaQuery()
                            .in(DictValue::getDictId, dictIds)
                            .last("limit 10000")
                            .orderByAsc(DictValue::getPriority)
                            .orderByAsc(DictValue::getId)).stream()
                    .collect(Collectors.groupingBy(DictValue::getDictId));
            records.forEach(e -> e.setValues(values.get(e.getId())));
        }
    }
}
