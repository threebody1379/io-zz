package io.zz.member.coupon.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.member.coupon.dao.CouponTemplateMapper;
import io.zz.member.coupon.entity.CouponTemplate;
import io.zz.member.coupon.entity.config.DiscountCouponConfig;
import io.zz.member.coupon.entity.config.FixedAmountCouponConfig;
import io.zz.member.coupon.event.inner.CouponEventCode;
import io.zz.member.coupon.event.inner.payload.CouponTemplateUpsertedPayload;
import io.zz.member.coupon.service.BeanConverter;
import io.zz.member.coupon.service.CouponTemplateService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 优惠券模板：模板定义的增改查统计。
 * 类型参数按 type 收敛在 config JSON 中，新增配置项只加配置类字段，不需要改表结构。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CouponTemplateServiceImpl extends ServiceImpl<CouponTemplateMapper, CouponTemplate>
        implements CouponTemplateService {

    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        CouponTemplate template = req.getTemplate();
        Zssert.checkNonNull(template, "优惠券模板不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：更新时按库中 type 校验 config，并判断类型是否发生变更
        CouponTemplateDTO exist = Optional.ofNullable(template.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        CouponTemplate.Type effectiveType = template.getType() != null
                ? template.getType()
                : (exist == null ? null : exist.getType());
        if (effectiveType != null && template.getConfig() != null) {
            checkConfig(effectiveType, template.getConfig());
        }
        Zssert.isTrue(template.getTotalCount() == null || template.getTotalCount() >= 0,
                "发行总量不能小于0");
        Zssert.isTrue(template.getIssuedCount() == null || template.getIssuedCount() >= 0,
                "已发放数量不能小于0");
        Zssert.isTrue(template.getPerMemberLimit() == null || template.getPerMemberLimit() >= 0,
                "每人限领不能小于0");
        Zssert.isTrue(template.getValidDays() == null || template.getValidDays() >= 0,
                "有效天数不能小于0");
        LocalDateTime grantStartTime = template.getGrantStartTime() != null
                ? template.getGrantStartTime()
                : (exist == null ? null : exist.getGrantStartTime());
        LocalDateTime grantEndTime = template.getGrantEndTime() != null
                ? template.getGrantEndTime()
                : (exist == null ? null : exist.getGrantEndTime());
        Zssert.isTrue(grantEndTime == null || grantStartTime == null || !grantEndTime.isBefore(grantStartTime),
                "可发放结束时间不能早于开始时间");

        boolean isChanged;
        if (template.getId() == null) {
            Zssert.checkStringNotEmpty(template.getName(), "模板名称不能为空");
            Zssert.checkNonNull(template.getType(), "券类型不能为空");
            Zssert.checkNonNull(template.getConfig(), "券配置不能为空");
            // 编码、已发放数量由后端生成 / 维护，前端不传
            template.setCode(generateUniqueCode());
            template.setIssuedCount(0);
            template.setGrantType(Optional.ofNullable(template.getGrantType())
                    .orElse(CouponTemplate.GrantType.MANUAL));
            template.setStatus(Optional.ofNullable(template.getStatus()).orElse(EnableEnum.ENABLE));
            template.setTotalCount(Optional.ofNullable(template.getTotalCount()).orElse(0));
            template.setPerMemberLimit(Optional.ofNullable(template.getPerMemberLimit()).orElse(0));
            template.setValidDays(Optional.ofNullable(template.getValidDays()).orElse(0));
            template.setCreator(req.getOperator().getOperatorName());
            template.setCreatorId(req.getOperator().getOperatorId());
            template.setModifier(req.getOperator().getOperatorName());
            template.setModifierId(req.getOperator().getOperatorId());
            if (template.getOrgId() == null) {
                template.setOrgId(req.getOperator().getOperatorOrgId());
                template.setOrgName(req.getOperator().getOperatorOrgName());
            }
            isChanged = true;
            save(template);
        } else {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "优惠券模板不存在");
            Zssert.check(template.getCode() == null, ResultCode.INVALID_PARAMS, "模板编码不能修改");
            Zssert.check(template.getIssuedCount() == null, ResultCode.INVALID_PARAMS, "已发放数量不能修改");
            if (template.getType() != null && template.getType() != exist.getType()) {
                Zssert.checkNonNull(template.getConfig(), ResultCode.INVALID_PARAMS,
                        "变更券类型时必须同时提交券配置");
            }
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(template, "id");
            template.setModifier(req.getOperator().getOperatorName());
            template.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(template);
            // 显式置空：updateById 忽略 null 字段，按前端指定的属性名转列名后单独 update
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<CouponTemplate> nullUpdater = Wrappers.<CouponTemplate>update()
                        .eq("id", template.getId());
                req.getUpdateNullFields().forEach(field ->
                        nullUpdater.set(EntityColumnUtils.columnOf(CouponTemplate.class, field), null));
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        CouponTemplateDTO upserted = list(ListReq.builder().id(template.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(CouponEventCode.COUPON_TEMPLATE_UPSERTED,
                    CouponTemplateUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .operator(req.getOperator())
                            .scene(req.getScene())
                            .eventId(UUIDBuilder.generateLongUuid())
                            .build());
        }
        return UpsertDTO.builder()
                .template(upserted)
                .build();
    }

    @Override
    public IPage<CouponTemplateDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<CouponTemplate> wrapper = req.toQueryWrapper();
        IPage<CouponTemplate> page = page(PageConverter.toMybatis(req, CouponTemplate.class), wrapper);
        return page.convert(beanConverter::fromCouponTemplate);
    }

    @Override
    public List<CouponTemplateDTO> list(ListReq req) {
        QueryWrapper<CouponTemplate> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromCouponTemplate)
                .collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(CouponTemplate.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 按券类型把 config JSON 反序列化成对应配置类后逐字段校验。
     */
    private void checkConfig(CouponTemplate.Type type, Map<String, Object> config) {
        switch (type) {
            case FIXED_AMOUNT -> {
                FixedAmountCouponConfig c = convertConfig(config, FixedAmountCouponConfig.class);
                Zssert.checkNonNull(c.getAmount(), "抵扣金额不能为空");
                Zssert.isTrue(c.getAmount().compareTo(BigDecimal.ZERO) > 0, "抵扣金额必须大于0");
                Zssert.isTrue(c.getMinOrderAmount() == null
                        || c.getMinOrderAmount().compareTo(BigDecimal.ZERO) >= 0, "最低订单金额不能小于0");
            }
            case DISCOUNT -> {
                DiscountCouponConfig c = convertConfig(config, DiscountCouponConfig.class);
                Zssert.checkNonNull(c.getRate(), "折扣率不能为空");
                Zssert.isTrue(c.getRate().compareTo(BigDecimal.ZERO) > 0
                        && c.getRate().compareTo(BigDecimal.ONE) < 0, "折扣率必须在0到1之间");
                Zssert.isTrue(c.getMinOrderAmount() == null
                        || c.getMinOrderAmount().compareTo(BigDecimal.ZERO) >= 0, "最低订单金额不能小于0");
                Zssert.isTrue(c.getMaxDiscountAmount() == null
                        || c.getMaxDiscountAmount().compareTo(BigDecimal.ZERO) >= 0, "最高优惠金额不能小于0");
            }
        }
    }

    private <T> T convertConfig(Map<String, Object> config, Class<T> configClass) {
        try {
            T value = JsonUtil.convert(config, configClass);
            Zssert.checkNonNull(value, "券配置不能为空");
            return value;
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("券配置格式错误");
        }
    }

    /**
     * 生成全局唯一的模板编码（冲突重试，极端兜底拼接纳秒）。
     */
    private String generateUniqueCode() {
        for (int i = 0; i < 10; i++) {
            String code = "CT" + UUIDBuilder.generateCode(8);
            if (lambdaQuery().eq(CouponTemplate::getCode, code).count() == 0) {
                return code;
            }
        }
        return "CT" + UUIDBuilder.generateCode(8) + (System.nanoTime() % 1000);
    }
}
