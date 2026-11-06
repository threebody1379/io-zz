package io.zz.ecs.member.benefit.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.member.benefit.dao.MemberBenefitRuleMapper;
import io.zz.ecs.member.benefit.entity.MemberBenefitRule;
import io.zz.ecs.member.benefit.entity.config.BirthdayGiftRuleConfig;
import io.zz.ecs.member.benefit.entity.config.DiscountRuleConfig;
import io.zz.ecs.member.benefit.entity.config.FreeShippingRuleConfig;
import io.zz.ecs.member.benefit.entity.config.PointMultiplierRuleConfig;
import io.zz.ecs.member.benefit.service.BeanConverter;
import io.zz.ecs.member.benefit.service.MemberBenefitRuleService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 会员权益规则：规则定义的增改查统计。
 * 规则参数按 type 收敛在 config JSON 中，新增配置项只加配置类字段，不需要改表结构。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberBenefitRuleServiceImpl extends ServiceImpl<MemberBenefitRuleMapper, MemberBenefitRule>
        implements MemberBenefitRuleService {

    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        MemberBenefitRule rule = req.getRule();
        Zssert.checkNonNull(rule, "权益规则不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：更新时按库中 type 校验 config，并判断类型是否发生变更
        MemberBenefitRuleDTO exist = Optional.ofNullable(rule.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        MemberBenefitRule.Type effectiveType = rule.getType() != null
                ? rule.getType()
                : (exist == null ? null : exist.getType());
        if (effectiveType != null && rule.getConfig() != null) {
            checkConfig(effectiveType, rule.getConfig());
        }
        Zssert.isTrue(rule.getValidDays() == null || rule.getValidDays() >= 0, "有效天数不能小于0");
        Zssert.isTrue(rule.getUseLimit() == null || rule.getUseLimit() >= 0, "使用次数上限不能小于0");

        if (rule.getId() == null) {
            Zssert.checkStringNotEmpty(rule.getName(), "规则名称不能为空");
            Zssert.checkNonNull(rule.getType(), "权益类型不能为空");
            Zssert.checkNonNull(rule.getConfig(), "规则配置不能为空");
            // 规则编码由后端自动生成，前端不传
            rule.setCode(generateUniqueCode());
            rule.setGrantType(Optional.ofNullable(rule.getGrantType()).orElse(MemberBenefitRule.GrantType.MANUAL));
            rule.setStatus(Optional.ofNullable(rule.getStatus()).orElse(EnableEnum.ENABLE));
            rule.setValidDays(Optional.ofNullable(rule.getValidDays()).orElse(0));
            rule.setUseLimit(Optional.ofNullable(rule.getUseLimit()).orElse(0));
            rule.setCreator(req.getOperator().getOperatorName());
            rule.setCreatorId(req.getOperator().getOperatorId());
            rule.setModifier(req.getOperator().getOperatorName());
            rule.setModifierId(req.getOperator().getOperatorId());
            if (rule.getOrgId() == null) {
                rule.setOrgId(req.getOperator().getOperatorOrgId());
                rule.setOrgName(req.getOperator().getOperatorOrgName());
            }
            save(rule);
        } else {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "权益规则不存在");
            Zssert.check(rule.getCode() == null, ResultCode.INVALID_PARAMS, "规则编码不能修改");
            // 改类型必须同时给出与新类型匹配的配置，避免存量 config 与新类型错配
            if (rule.getType() != null && rule.getType() != exist.getType()) {
                Zssert.checkNonNull(rule.getConfig(), ResultCode.INVALID_PARAMS, "变更权益类型时必须同时提交规则配置");
            }
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(rule, "id");
            rule.setModifier(req.getOperator().getOperatorName());
            rule.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                updateById(rule);
            }
            // 显式置空：updateById 忽略 null 字段，按前端指定的属性名转列名后单独 update
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<MemberBenefitRule> nullUpdater = Wrappers.<MemberBenefitRule>update()
                        .eq("id", rule.getId());
                req.getUpdateNullFields().forEach(field -> nullUpdater.set(EntityColumnUtils.columnOf(MemberBenefitRule.class, field), null));
                update(nullUpdater);
            }
        }

        MemberBenefitRuleDTO upserted = list(ListReq.builder().id(rule.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .rule(upserted)
                .build();
    }

    @Override
    public IPage<MemberBenefitRuleDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<MemberBenefitRule> wrapper = req.toQueryWrapper();
        IPage<MemberBenefitRule> page = page(PageConverter.toMybatis(req, MemberBenefitRule.class), wrapper);
        return page.convert(beanConverter::fromMemberBenefitRule);
    }

    @Override
    public List<MemberBenefitRuleDTO> list(ListReq req) {
        QueryWrapper<MemberBenefitRule> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromMemberBenefitRule)
                .collect(Collectors.toList());
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(MemberBenefitRule.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 规则配置校验：按 type 把 config JSON 反序列化成对应配置类后逐字段校验。
     * 新增时 type/config 必填；更新时只改 config 则沿用库中 type。
     */
    private void checkConfig(MemberBenefitRule.Type type, Map<String, Object> config) {
        switch (type) {
            case DISCOUNT -> {
                DiscountRuleConfig c = convertConfig(config, DiscountRuleConfig.class);
                Zssert.checkNonNull(c.getDiscountRate(), "折扣率不能为空");
                Zssert.isTrue(c.getDiscountRate().signum() > 0
                                && c.getDiscountRate().compareTo(BigDecimal.ONE) <= 0,
                        "折扣率必须在 (0,1] 区间");
                Zssert.isTrue(c.getMinAmount() == null || c.getMinAmount().signum() >= 0,
                        "订单门槛金额不能小于0");
                Zssert.isTrue(c.getMaxDiscountAmount() == null || c.getMaxDiscountAmount().signum() > 0,
                        "单笔最多优惠金额必须大于0");
            }
            case FREE_SHIPPING -> {
                FreeShippingRuleConfig c = convertConfig(config, FreeShippingRuleConfig.class);
                Zssert.isTrue(c.getMinAmount() == null || c.getMinAmount().signum() >= 0,
                        "包邮门槛金额不能小于0");
                Zssert.isTrue(c.getMaxShippingFee() == null || c.getMaxShippingFee().signum() > 0,
                        "单笔最多减免运费必须大于0");
            }
            case POINT_MULTIPLIER -> {
                PointMultiplierRuleConfig c = convertConfig(config, PointMultiplierRuleConfig.class);
                Zssert.checkNonNull(c.getMultiplier(), "积分倍率不能为空");
                Zssert.isTrue(c.getMultiplier().compareTo(BigDecimal.ONE) >= 0, "积分倍率不能小于1");
                Zssert.isTrue(c.getMaxPointsPerTrans() == null || c.getMaxPointsPerTrans() >= 0,
                        "单笔最多额外积分不能小于0");
            }
            case BIRTHDAY_GIFT -> {
                BirthdayGiftRuleConfig c = convertConfig(config, BirthdayGiftRuleConfig.class);
                Zssert.checkNonNull(c.getGiftPoints(), "赠送积分不能为空");
                Zssert.isTrue(c.getGiftPoints() > 0, "赠送积分必须大于0");
                Zssert.isTrue(c.getAdvanceDays() == null || c.getAdvanceDays() >= 0,
                        "提前发放天数不能小于0");
            }
        }
    }

    /**
     * 生成全局唯一的规则编码（冲突重试，极端兜底拼接纳秒）。
     */
    private String generateUniqueCode() {
        for (int i = 0; i < 10; i++) {
            String code = "BR" + UUIDBuilder.generateCode(8);
            if (lambdaQuery().eq(MemberBenefitRule::getCode, code).count() == 0) {
                return code;
            }
        }
        return "BR" + UUIDBuilder.generateCode(8) + (System.nanoTime() % 1000);
    }

    private <T> T convertConfig(Map<String, Object> config, Class<T> configClass) {
        try {
            T value = JsonUtil.convert(config, configClass);
            Zssert.checkNonNull(value, "规则配置不能为空");
            return value;
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("规则配置格式错误");
        }
    }
}
