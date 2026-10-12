package io.zz.infra.mcs.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.mcs.dao.McsRuleMapper;
import io.zz.infra.mcs.entity.McsRule;
import io.zz.infra.mcs.event.inner.McsRuleEventCode;
import io.zz.infra.mcs.event.inner.payload.McsRuleUpsertedPayload;
import io.zz.infra.mcs.service.BeanConverter;
import io.zz.infra.mcs.service.McsRuleService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class McsRuleServiceImpl extends ServiceImpl<McsRuleMapper, McsRule> implements McsRuleService {

    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        McsRule rule = req.getRule();
        Zssert.checkNonNull(rule, "消息规则不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        if (rule.getId() == null) {
            Zssert.checkStringNotEmpty(rule.getCode(), "新增规则时编码 code 不能为空");
        }

        // 编码唯一（自身排除）
        if (rule.getCode() != null) {
            Long cnt = count(Wrappers.<McsRule>lambdaQuery()
                    .eq(McsRule::getCode, rule.getCode())
                    .ne(rule.getId() != null, McsRule::getId, rule.getId()));
            Zssert.check(cnt == 0, ResultCode.INVALID_PARAMS, "规则编码 code 已存在");
        }

        // 旧值：用于特性位叠加与事件 oldValue
        McsRuleDTO exist = Optional.ofNullable(rule.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(McsRule::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            rule.setFeature(feature);
        }

        boolean isChanged;
        if (rule.getId() == null) {
            rule.setStatus(Optional.ofNullable(rule.getStatus()).orElse(EnableEnum.ENABLE));
            rule.setCreator(req.getOperator().getOperatorName());
            rule.setCreatorId(req.getOperator().getOperatorId());
            rule.setModifier(req.getOperator().getOperatorName());
            rule.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(rule);
        } else {
            rule.setModifier(req.getOperator().getOperatorName());
            rule.setModifierId(req.getOperator().getOperatorId());
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(rule, "id");
            isChanged = nonNullContent && updateById(rule);
        }

        McsRuleDTO upserted = list(ListReq.builder().id(rule.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(McsRuleEventCode.MCS_RULE_UPSERTED,
                    McsRuleUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .rule(upserted)
                .build();
    }

    @Override
    public IPage<McsRuleDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<McsRule> wrapper = req.toQueryWrapper();
        IPage<McsRule> page = page(PageConverter.toMybatis(req, McsRule.class), wrapper);
        return page.convert(beanConverter::fromMcsRule);
    }

    @Override
    public List<McsRuleDTO> list(ListReq req) {
        QueryWrapper<McsRule> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromMcsRule)
                .collect(Collectors.toList());
    }
}
