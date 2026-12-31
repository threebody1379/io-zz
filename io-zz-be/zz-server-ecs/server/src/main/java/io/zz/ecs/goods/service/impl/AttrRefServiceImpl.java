package io.zz.ecs.goods.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.goods.dao.AttrRefMapper;
import io.zz.ecs.goods.entity.AttrRef;
import io.zz.ecs.goods.entity.RefTypeEnum;
import io.zz.ecs.goods.service.AttrRefService;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 商品属性关联值（通用）维护：按 (ref_type, ref_id) 组织，支持替换式写入。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttrRefServiceImpl extends ServiceImpl<AttrRefMapper, AttrRef> implements AttrRefService {

    @Override
    public Map<Long, List<AttrRef>> listByRefs(RefTypeEnum refType, Collection<Long> refIds) {
        if (CollectionUtils.isEmpty(refIds)) {
            return Map.of();
        }
        return list(Wrappers.<AttrRef>lambdaQuery()
                .eq(AttrRef::getRefType, refType)
                .in(AttrRef::getRefId, refIds)
                .last("limit 10000"))
                .stream()
                .collect(Collectors.groupingBy(AttrRef::getRefId));
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void replaceRefs(RefTypeEnum refType, Long refId, List<AttrRef> refs, WebOperator operator) {
        Zssert.checkNonNull(refId, "关联对象ID不能为空");
        // 先删后插：ref 维度全量覆盖
        remove(Wrappers.<AttrRef>lambdaQuery()
                .eq(AttrRef::getRefType, refType)
                .eq(AttrRef::getRefId, refId));
        if (CollectionUtils.isEmpty(refs)) {
            return;
        }
        List<AttrRef> toSave = refs.stream()
                .map(r -> AttrRef.builder()
                        .refType(refType)
                        .refId(refId)
                        .attrId(r.getAttrId())
                        .attrCode(r.getAttrCode())
                        .attrName(r.getAttrName())
                        .attrValue(r.getAttrValue())
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build())
                .collect(Collectors.toList());
        saveBatch(toSave);
    }
}
