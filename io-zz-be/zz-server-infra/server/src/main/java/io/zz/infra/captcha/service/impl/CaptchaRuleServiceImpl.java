package io.zz.infra.captcha.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import io.zz.infra.captcha.dao.CaptchaRuleMapper;
import io.zz.infra.captcha.entity.CaptchaRule;
import io.zz.infra.captcha.event.inner.CaptchaEventCode;
import io.zz.infra.captcha.event.inner.payload.CaptchaRuleUpsertedPayload;
import io.zz.infra.captcha.service.CaptchaBeanConverter;
import io.zz.infra.captcha.service.CaptchaRuleService;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.support.redis.coordinate.EntityCoordinate;
import io.zz.support.redis.limiter.RateLimiterBuilder;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 验证码规则维护（管理端配置）：发送通道/模板/位数/有效期等。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CaptchaRuleServiceImpl extends ServiceImpl<CaptchaRuleMapper, CaptchaRule> implements CaptchaRuleService {

    private final EventProducer eventProducer;
    private final CaptchaBeanConverter captchaBeanConverter;
    private final ObjectProvider<RateLimiterBuilder> rateLimiterBuilderProvider;
    private final ObjectProvider<EntityCoordinate> entityCoordinateProvider;

    private final LoadingCache<String, RateLimitedCaptchaRule> rateLimitedCache = CacheBuilder.newBuilder()
            .expireAfterAccess(Duration.ofMinutes(5))
            .build(new CacheLoader<>() {
                @Override
                public RateLimitedCaptchaRule load(String key) throws Exception {
                    CaptchaRuleDTO rule = list(ListReq.builder()
                            .code(key)
                            .build()).stream().findFirst().orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
                    RateLimiterBuilder ifAvailable = rateLimiterBuilderProvider.getIfAvailable();
                    return RateLimitedCaptchaRule.builder()
                            .rule(rule)
                            .rateLimiter(Optional.ofNullable(ifAvailable).map(e -> e.build(key, rule.getLimitRule())).orElse(null))
                            .build();
                }
            });
    private final AppRuntime appRuntime;

    @PostConstruct
    public void init() {
        EntityCoordinate entityCoordinate = entityCoordinateProvider.getIfAvailable();
        if (entityCoordinate != null) {
            entityCoordinate.register(new EntityCoordinate.CoordinateListener(
                    e -> e.getServername().equals(appRuntime.getServername())
                            && CaptchaRule.class.getSimpleName().equals(e.getEntityName()),
                    e -> rateLimitedCache.invalidate(e.getEntityKey())));
        }
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        CaptchaRule rule = req.getRule();
        Zssert.checkNonNull(rule, "验证码规则不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        if (rule.getId() == null) {
            Zssert.checkStringNotEmpty(rule.getCode(), "规则编码(code)不能为空");
            Zssert.checkNonNull(rule.getType(), "发送通道(type)不能为空");
            if (rule.getDigit() == null) {
                rule.setDigit(6);
            }
            if (rule.getExpireSeconds() == null) {
                rule.setExpireSeconds(300L);
            }
        }
        if (rule.getDigit() != null) {
            Zssert.check(rule.getDigit() >= 4 && rule.getDigit() <= 10,
                    ResultCode.INVALID_PARAMS, "验证码位数(digit)必须在 4-10 之间");
        }
        if (rule.getExpireSeconds() != null) {
            Zssert.check(rule.getExpireSeconds() > 0,
                    ResultCode.INVALID_PARAMS, "有效期(expireSeconds)必须大于0");
        }

        // 旧值：用于事件 oldValue
        CaptchaRuleDTO exist = Optional.ofNullable(rule.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        boolean isChanged;
        if (rule.getId() == null) {
            rule.setCreator(req.getOperator().getOperatorName());
            rule.setCreatorId(req.getOperator().getOperatorId());
            rule.setModifier(req.getOperator().getOperatorName());
            rule.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(rule);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(rule, "id");
            rule.setModifier(req.getOperator().getOperatorName());
            rule.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(rule);
        }

        CaptchaRuleDTO upserted = list(ListReq.builder().id(rule.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            // 规则变更：立即失效本节点限流缓存，并广播给其它节点同步失效
            Optional.ofNullable(entityCoordinateProvider.getIfAvailable())
                    .ifPresent(e -> e.notify(EntityCoordinate.PublishEntity.builder()
                            .entityName(CaptchaRule.class.getSimpleName())
                            .entityKey(rule.getCode())
                            .build()));
            eventProducer.send(CaptchaEventCode.CAPTCHA_RULE_UPSERTED,
                    CaptchaRuleUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .rule(upserted)
                .build();
    }

    @Override
    public RateLimitedCaptchaRule getRatelLimitedByCode(String code) {
        return rateLimitedCache.getUnchecked(code);
    }

    @Override
    public IPage<CaptchaRuleDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<CaptchaRule> wrapper = req.toQueryWrapper();
        IPage<CaptchaRule> page = page(PageConverter.toMybatis(req, CaptchaRule.class), wrapper);
        return page.convert(captchaBeanConverter::fromCaptchaRule);
    }

    @Override
    public List<CaptchaRuleDTO> list(ListReq req) {
        QueryWrapper<CaptchaRule> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(captchaBeanConverter::fromCaptchaRule)
                .collect(Collectors.toList());
    }
}
