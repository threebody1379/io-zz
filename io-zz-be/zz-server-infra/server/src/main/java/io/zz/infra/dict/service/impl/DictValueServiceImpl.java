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
import io.zz.infra.dict.event.inner.payload.DictValueUpsertedPayload;
import io.zz.infra.dict.service.DictBeanConverter;
import io.zz.infra.dict.service.DictValueService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 顶级取值的 parentId 统一为 0，避免 null 参与比较。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DictValueServiceImpl extends ServiceImpl<DictValueMapper, DictValue> implements DictValueService {

    private static final Long TOP_PARENT_ID = 0L;
    private static final Integer DEFAULT_PRIORITY = 100;

    private final EventProducer eventProducer;
    private final DictBeanConverter dictBeanConverter;
    private final DictMapper dictMapper;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        DictValue dictValue = req.getDictValue();
        Zssert.checkNonNull(dictValue, "字典取值不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于事件 oldValue
        DictValueDTO exist = Optional.ofNullable(dictValue.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        boolean isChanged;
        if (dictValue.getId() == null) {
            checkDictExists(dictValue.getDictId());
            Zssert.checkStringNotEmpty(dictValue.getCode(), "取值编码不能为空");
            checkCodeUnique(dictValue.getDictId(), dictValue.getCode(), null);
            checkParent(dictValue.getDictId(), dictValue.getParentId(), null);

            if (dictValue.getValueType() == null) {
                dictValue.setValueType(DictValue.ValueType.TEXT);
            }
            if (dictValue.getPriority() == null) {
                dictValue.setPriority(DEFAULT_PRIORITY);
            }
            if (dictValue.getStatus() == null) {
                dictValue.setStatus(EnableEnum.ENABLE);
            }
            dictValue.setParentId(Optional.ofNullable(dictValue.getParentId()).orElse(TOP_PARENT_ID));

            dictValue.setCreator(req.getOperator().getOperatorName());
            dictValue.setCreatorId(req.getOperator().getOperatorId());
            dictValue.setModifier(req.getOperator().getOperatorName());
            dictValue.setModifierId(req.getOperator().getOperatorId());

            isChanged = true;
            save(dictValue);
        } else {
            Zssert.check(exist != null, ResultCode.ENTITY_NOT_FOUND, "字典取值不存在");
            // 已存在的取值不允许改挂到别的字典下
            Zssert.check(dictValue.getDictId() == null || dictValue.getDictId().equals(exist.getDictId()),
                    ResultCode.INVALID_PARAMS, "所属字典不能修改");
            // 编码变更时校验同字典下唯一（排除自身）
            if (StringUtils.isNotBlank(dictValue.getCode())) {
                checkCodeUnique(exist.getDictId(), dictValue.getCode(), dictValue.getId());
            }
            checkParent(exist.getDictId(), dictValue.getParentId(), dictValue.getId());

            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(dictValue, "id");
            dictValue.setModifier(req.getOperator().getOperatorName());
            dictValue.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(dictValue);
        }

        DictValueDTO upserted = list(ListReq.builder().id(dictValue.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            // 取值变更 → 所属字典水位 +1：调用方可据此判断本地缓存是否需要刷新
            // 用 SQL 自增而非先查后改，避免并发更新互相覆盖
            dictMapper.update(null, Wrappers.<Dict>lambdaUpdate()
                    .setSql("watermark = watermark + 1")
                    .eq(Dict::getId, upserted.getDictId()));
            eventProducer.send(DictEventCode.DICT_VALUE_UPSERTED,
                    DictValueUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .dictValue(upserted)
                .build();
    }

    @Override
    public IPage<DictValueDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("priority__ASC", "id__ASC"));
        }
        QueryWrapper<DictValue> wrapper = req.toQueryWrapper(applicationContext);
        IPage<DictValue> page = page(PageConverter.toMybatis(req, DictValue.class), wrapper);

        return page.convert(dictBeanConverter::fromDictValue);
    }

    @Override
    public List<DictValueDTO> list(ListReq req) {
        QueryWrapper<DictValue> wrapper = req.toQueryWrapper(applicationContext)
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        } else {
            wrapper.lambda().orderByAsc(DictValue::getPriority).orderByAsc(DictValue::getId);
        }
        return list(wrapper).stream()
                .map(dictBeanConverter::fromDictValue)
                .collect(Collectors.toList());
    }

    @Override
    public List<DictValueTreeNodeDTO> tree(TreeReq req) {
        // 树必须限定在某个（些）字典内，否则会把不同字典的取值混成一棵树
        Zssert.check(req.getDictId() != null || !CollectionUtils.isEmpty(req.getDictIds()),
                ResultCode.INVALID_PARAMS, "必须指定所属字典");

        List<DictValueTreeNodeDTO> nodes = list(req).stream()
                .map(dictBeanConverter::dictValueToTree)
                .toList();
        // 顶级取值 parentId 为 0；未指定 rootId 时从顶级开始构建
        return TreeUtils.buildTree(nodes, Optional.ofNullable(req.getRootId()).orElse(TOP_PARENT_ID));
    }

    /**
     * 所属字典必须存在。
     */
    private void checkDictExists(Long dictId) {
        Zssert.checkNonNull(dictId, "所属字典不能为空");
        Zssert.isTrue(dictMapper.selectCount(Wrappers.<Dict>lambdaQuery()
                        .eq(Dict::getId, dictId)
                        .last("limit 1")) > 0,
                ResultCode.INVALID_PARAMS, "字典不存在");
    }

    /**
     * 同一字典下取值编码唯一。
     */
    private void checkCodeUnique(Long dictId, String code, Long excludeId) {
        if (StringUtils.isBlank(code)) {
            return;
        }
        long cnt = count(Wrappers.<DictValue>lambdaQuery()
                .eq(DictValue::getDictId, dictId)
                .eq(DictValue::getCode, code)
                .ne(excludeId != null, DictValue::getId, excludeId));
        Zssert.isTrue(cnt == 0, ResultCode.INVALID_PARAMS, "同一字典下取值编码已存在");
    }

    /**
     * 父级取值必须存在且同属一个字典；不允许把自身设为父级（避免成环）。
     */
    private void checkParent(Long dictId, Long parentId, Long selfId) {
        if (parentId == null || TOP_PARENT_ID.equals(parentId)) {
            return;
        }
        Zssert.check(!Objects.equals(parentId, selfId), ResultCode.INVALID_PARAMS, "父级不能是自身");
        DictValue parent = getById(parentId);
        Zssert.checkNonNull(parent, ResultCode.INVALID_PARAMS, "父级取值不存在");
        Zssert.check(Objects.equals(parent.getDictId(), dictId),
                ResultCode.INVALID_PARAMS, "父级取值不属于该字典");
    }
}
