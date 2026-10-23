package io.zz.ecs.member.account.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.member.account.dao.MemberAccountPointRuleMapper;
import io.zz.ecs.member.account.entity.MemberAccountPointRule;
import io.zz.ecs.member.account.entity.config.CheckinRuleConfig;
import io.zz.ecs.member.account.entity.config.ConsumptionRuleConfig;
import io.zz.ecs.member.account.entity.config.DeductRuleConfig;
import io.zz.ecs.member.account.service.BeanConverter;
import io.zz.ecs.member.account.service.MemberAccountPointRuleService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 会员积分规则（获得/消耗）：规则定义的增改查统计。
 * 规则参数按 type 收敛在 config JSON 中，新增配置项只加配置类字段，不需要改表结构。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberAccountPointRuleServiceImpl extends ServiceImpl<MemberAccountPointRuleMapper, MemberAccountPointRule> implements MemberAccountPointRuleService {

    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        MemberAccountPointRule rule = req.getRule();
        Zssert.checkNonNull(rule, "积分规则不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        checkTypeAndDirection(rule);
        checkConfig(rule);

        MemberAccountPointRuleDTO exist = Optional.ofNullable(rule.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        boolean isChanged;
        if (rule.getId() == null) {
            Zssert.checkStringNotEmpty(rule.getName(), "规则名称不能为空");
            // 规则编码由后端自动生成，前端不传
            rule.setCode(generateUniqueCode());
            rule.setStatus(Optional.ofNullable(rule.getStatus()).orElse(EnableEnum.ENABLE));
            rule.setCreator(req.getOperator().getOperatorName());
            rule.setCreatorId(req.getOperator().getOperatorId());
            rule.setModifier(req.getOperator().getOperatorName());
            rule.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(rule);
        } else {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "积分规则不存在");
            Zssert.check(rule.getCode() == null, ResultCode.INVALID_PARAMS, "规则编码不能修改");
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(rule, "id");
            rule.setModifier(req.getOperator().getOperatorName());
            rule.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(rule);
        }

        MemberAccountPointRuleDTO upserted = list(ListReq.builder().id(rule.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .rule(upserted)
                .build();
    }

    @Override
    public IPage<MemberAccountPointRuleDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<MemberAccountPointRule> wrapper = req.toQueryWrapper();
        IPage<MemberAccountPointRule> page = page(PageConverter.toMybatis(req, MemberAccountPointRule.class), wrapper);

        IPage<MemberAccountPointRuleDTO> res = page.convert(beanConverter::fromMemberAccountPointRule);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        return res;
    }

    @Override
    public List<MemberAccountPointRuleDTO> list(ListReq req) {
        QueryWrapper<MemberAccountPointRule> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        return list(wrapper).stream()
                .map(beanConverter::fromMemberAccountPointRule)
                .collect(Collectors.toList());
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(MemberAccountPointRule.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 类型与方向校验：方向与类型一一对应，未传方向时按类型补全。
     */
    private void checkTypeAndDirection(MemberAccountPointRule rule) {
        Zssert.checkNonNull(rule.getType(), "规则类型不能为空");
        if (rule.getDirection() == null) {
            rule.setDirection(rule.getType().getDirection());
        } else {
            Zssert.check(rule.getType().getDirection() == rule.getDirection(),
                    ResultCode.INVALID_PARAMS, "规则类型与积分方向不一致");
        }
    }

    /**
     * 规则配置校验：按 type 把 config JSON 反序列化成对应配置类后逐字段校验，
     * 反序列化失败（缺字段/类型不匹配）直接视为配置格式错误。
     */
    private void checkConfig(MemberAccountPointRule rule) {
        Zssert.checkNonNull(rule.getConfig(), "规则配置不能为空");
        switch (rule.getType()) {
            case CONSUMPTION -> {
                ConsumptionRuleConfig config = convertConfig(rule, ConsumptionRuleConfig.class);
                Zssert.checkNonNull(config.getSpendAmount(), "每消费金额不能为空");
                Zssert.isTrue(config.getSpendAmount().signum() > 0, "每消费金额必须大于0");
                Zssert.checkNonNull(config.getEarnPoints(), "每消费可获得积分不能为空");
                Zssert.isTrue(config.getEarnPoints() > 0, "每消费可获得积分必须大于0");
                Zssert.isTrue(config.getMaxPointsPerTrans() == null || config.getMaxPointsPerTrans() >= 0,
                        "单笔最多积分不能小于0");
            }
            case CHECKIN -> {
                CheckinRuleConfig config = convertConfig(rule, CheckinRuleConfig.class);
                Zssert.checkNonNull(config.getPointsPerCheckin(), "每次签到积分不能为空");
                Zssert.isTrue(config.getPointsPerCheckin() > 0, "每次签到积分必须大于0");
                Zssert.isTrue(config.getCycleDays() == null || config.getCycleDays() >= 0,
                        "签到循环周期不能小于0");
                Zssert.isTrue(config.getCycleBonusPoints() == null || config.getCycleBonusPoints() >= 0,
                        "周期奖励积分不能小于0");
            }
            case DEDUCT -> {
                DeductRuleConfig config = convertConfig(rule, DeductRuleConfig.class);
                Zssert.checkNonNull(config.getPointsPerAmount(), "每抵扣1元所需积分不能为空");
                Zssert.isTrue(config.getPointsPerAmount() > 0, "每抵扣1元所需积分必须大于0");
                Zssert.isTrue(config.getMaxDeductAmount() == null
                                || config.getMaxDeductAmount().signum() > 0,
                        "单笔最多抵扣金额必须大于0");
            }
        }
    }

    /**
     * 生成全局唯一的规则编码（冲突重试，极端兜底拼接纳秒）。
     */
    private String generateUniqueCode() {
        for (int i = 0; i < 10; i++) {
            String code = UUIDBuilder.generateCode(8);
            if (lambdaQuery().eq(MemberAccountPointRule::getCode, code).count() == 0) {
                return code;
            }
        }
        return UUIDBuilder.generateCode(8) + (System.nanoTime() % 1000);
    }

    private <T> T convertConfig(MemberAccountPointRule rule, Class<T> configClass) {
        try {
            T config = JsonUtil.convert(rule.getConfig(), configClass);
            Zssert.checkNonNull(config, "规则配置不能为空");
            return config;
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("规则配置格式错误");
        }
    }
}
