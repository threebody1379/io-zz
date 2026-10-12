package io.zz.infra.email.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import io.zz.infra.email.dao.EmailProviderMapper;
import io.zz.infra.email.dao.EmailRuleMapper;
import io.zz.infra.email.entity.EmailProvider;
import io.zz.infra.email.entity.EmailRule;
import io.zz.infra.email.service.EmailBeanConverter;
import io.zz.infra.email.service.EmailProviderService;
import io.zz.infra.email.service.EmailRuleService;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.redis.coordinate.EntityCoordinate;
import io.zz.support.redis.limiter.RateLimiterBuilder;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailRuleServiceImpl extends ServiceImpl<EmailRuleMapper, EmailRule> implements EmailRuleService {

    private final EmailBeanConverter emailBeanConverter;
    private final EmailProviderMapper emailProviderMapper;
    private final EmailProviderService emailProviderService;
    private final ObjectProvider<RateLimiterBuilder> rateLimiterBuilderProvider;
    private final ObjectProvider<EntityCoordinate> entityCoordinateProvider;
    private final AppRuntime appRuntime;

    /**
     * 规则 + 限流器缓存：code -> (规则, RateLimiter)，带 EntityCoordinate 跨节点失效
     */
    private final LoadingCache<String, RateLimitedEmailRule> rateLimitedCache = CacheBuilder.newBuilder()
            .expireAfterAccess(Duration.ofMinutes(5))
            .build(new CacheLoader<>() {
                @Override
                public RateLimitedEmailRule load(String key) {
                    EmailRuleDTO rule = list(ListReq.builder()
                            .code(key)
                            .limitSize(1)
                            .build()).stream()
                            .findFirst()
                            .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
                    RateLimiterBuilder ifAvailable = rateLimiterBuilderProvider.getIfAvailable();
                    return RateLimitedEmailRule.builder()
                            .rule(rule)
                            .rateLimiter(Optional.ofNullable(ifAvailable).map(e -> e.build(key, rule.getLimitRule())).orElse(null))
                            .build();
                }
            });

    @PostConstruct
    public void init() {
        EntityCoordinate entityCoordinate = entityCoordinateProvider.getIfAvailable();
        if (entityCoordinate != null) {
            entityCoordinate.register(new EntityCoordinate.CoordinateListener(
                    e -> e.getServername().equals(appRuntime.getServername())
                            && EmailRule.class.getSimpleName().equals(e.getEntityName()),
                    e -> rateLimitedCache.invalidate(e.getEntityKey())));
        }
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        EmailRule rule = req.getRule();
        Zssert.checkNonNull(rule, "邮件规则不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        EmailRuleDTO exist = Optional.ofNullable(rule.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(EmailRule::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            rule.setFeature(feature);
        }

        if (StringUtils.isNotBlank(rule.getProviderCode())) {
            boolean providerExist = emailProviderMapper.selectCount(Wrappers.<EmailProvider>lambdaQuery()
                    .eq(EmailProvider::getCode, rule.getProviderCode())
                    .last("limit 1")) > 0;
            Zssert.isTrue(providerExist, ResultCode.INVALID_PARAMS, "邮件供应商不存在");
        }

        boolean isChanged;
        if (rule.getId() == null) {
            Zssert.checkStringNotEmpty(rule.getCode(), "规则编码不能为空");
            if (StringUtils.isBlank(rule.getContentBuilder())) {
                rule.setContentBuilder("simpleBuilder");
            }
            if (rule.getPriority() == null) {
                rule.setPriority(100);
            }
            if (rule.getStatus() == null) {
                rule.setStatus(EmailRule.Status.ENABLED);
            }

            rule.setCreator(req.getOperator().getOperatorName());
            rule.setCreatorId(req.getOperator().getOperatorId());
            rule.setModifier(req.getOperator().getOperatorName());
            rule.setModifierId(req.getOperator().getOperatorId());

            isChanged = true;
            save(rule);
        } else {
            // XXX: 当update中除id外其他字段都是null时，会出现sql异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(rule, "id");
            rule.setModifier(req.getOperator().getOperatorName());
            rule.setModifierId(req.getOperator().getOperatorId());

            isChanged = nonNullContent && updateById(rule);
        }

        EmailRuleDTO upserted = list(ListReq.builder().id(rule.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            // 规则发生实际变化，失效本节点限流缓存并广播给其它节点同步失效
            Optional.ofNullable(entityCoordinateProvider.getIfAvailable())
                    .ifPresent(e -> e.notify(EntityCoordinate.PublishEntity.builder()
                            .entityName(EmailRule.class.getSimpleName())
                            .entityKey(rule.getCode())
                            .build()));
        }
        return UpsertDTO.builder()
                .rule(upserted)
                .build();
    }

    @Override
    public RateLimitedEmailRule getRateLimitedByCode(String code) {
        return rateLimitedCache.getUnchecked(code);
    }

    @Override
    public IPage<EmailRuleDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<EmailRule> wrapper = req.toQueryWrapper();
        IPage<EmailRule> page = page(PageConverter.toMybatis(req, EmailRule.class), wrapper);

        IPage<EmailRuleDTO> res = page.convert(emailBeanConverter::fromEmailRule);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<EmailRuleDTO> list(ListReq req) {
        QueryWrapper<EmailRule> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<EmailRuleDTO> list = list(wrapper).stream()
                .map(emailBeanConverter::fromEmailRule)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    private void assemble(List<EmailRuleDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        if (BooleanUtils.isTrue(req.getNeedProvider())) {
            Set<String> providerCodes = records.stream()
                    .map(EmailRule::getProviderCode)
                    .filter(StringUtils::isNotBlank)
                    .collect(Collectors.toSet());
            if (CollectionUtils.isEmpty(providerCodes)) {
                return;
            }
            Map<String, EmailProviderService.EmailProviderDTO> providers = emailProviderService.list(
                            EmailProviderService.ListReq.builder()
                                    .codes(providerCodes)
                                    .limitSize(200)
                                    .build()).stream()
                    .collect(Collectors.toMap(EmailProvider::getCode, e -> e, (a, b) -> a));
            records.forEach(e -> e.setProvider(providers.get(e.getProviderCode())));
        }
    }
}
