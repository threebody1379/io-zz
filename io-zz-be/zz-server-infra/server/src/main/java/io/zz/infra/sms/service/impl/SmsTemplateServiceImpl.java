package io.zz.infra.sms.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import io.zz.infra.sms.dao.SmsProviderMapper;
import io.zz.infra.sms.dao.SmsTemplateMapper;
import io.zz.infra.sms.entity.SmsProvider;
import io.zz.infra.sms.entity.SmsTemplate;
import io.zz.infra.sms.service.SmsBeanConverter;
import io.zz.infra.sms.service.SmsProviderService;
import io.zz.infra.sms.service.SmsTemplateService;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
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
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class SmsTemplateServiceImpl extends ServiceImpl<SmsTemplateMapper, SmsTemplate> implements SmsTemplateService {

    private final SmsBeanConverter smsBeanConverter;
    private final SmsProviderMapper smsProviderMapper;
    private final SmsProviderService smsProviderService;
    private final ObjectProvider<RateLimiterBuilder> rateLimiterBuilderProvider;
    private final ObjectProvider<EntityCoordinate> entityCoordinateProvider;
    private final AppRuntime appRuntime;

    /**
     * 规则 + 限流器缓存：code -> (模板, RateLimiter)，带 EntityCoordinate 跨节点失效
     */
    private final LoadingCache<String, RateLimitedSmsTemplate> rateLimitedCache = CacheBuilder.newBuilder()
            .expireAfterAccess(Duration.ofMinutes(5))
            .build(new CacheLoader<>() {
                @Override
                public RateLimitedSmsTemplate load(String key) {
                    SmsTemplateDTO template = list(ListReq.builder()
                            .code(key)
                            .limitSize(1)
                            .build()).stream()
                            .findFirst()
                            .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
                    RateLimiterBuilder ifAvailable = rateLimiterBuilderProvider.getIfAvailable();
                    return RateLimitedSmsTemplate.builder()
                            .template(template)
                            .rateLimiter(Optional.ofNullable(ifAvailable).map(e -> e.build(key, template.getLimitRule())).orElse(null))
                            .build();
                }
            });

    @PostConstruct
    public void init() {
        EntityCoordinate entityCoordinate = entityCoordinateProvider.getIfAvailable();
        if (entityCoordinate != null) {
            entityCoordinate.register(new EntityCoordinate.CoordinateListener(
                    e -> e.getServername().equals(appRuntime.getServername())
                            && SmsTemplate.class.getSimpleName().equals(e.getEntityName()),
                    e -> rateLimitedCache.invalidate(e.getEntityKey())));
        }
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        SmsTemplate template = req.getTemplate();
        Zssert.checkNonNull(template, "短信模板不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        SmsTemplateDTO exist = Optional.ofNullable(template.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        // 校验模板引用的供应商编码均存在
        Set<String> providerCodes = Optional.ofNullable(template.getProviders()).orElse(List.of()).stream()
                .map(SmsTemplate.ProviderMeta::getCode)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toSet());
        if (!CollectionUtils.isEmpty(providerCodes)) {
            boolean providerExist = smsProviderMapper.selectCount(Wrappers.<SmsProvider>lambdaQuery()
                    .in(SmsProvider::getCode, providerCodes)
                    .last("limit 1")) >= providerCodes.size();
            Zssert.isTrue(providerExist, ResultCode.INVALID_PARAMS, "短信供应商不存在");
        }

        boolean isChanged;
        if (template.getId() == null) {
            Zssert.checkStringNotEmpty(template.getCode(), "模板编码不能为空");
            if (template.getStatus() == null) {
                template.setStatus(SmsTemplate.Status.ENABLED);
            }
            if (template.getMaxRetryCount() == null) {
                template.setMaxRetryCount(3);
            }

            template.setCreator(req.getOperator().getOperatorName());
            template.setCreatorId(req.getOperator().getOperatorId());
            template.setModifier(req.getOperator().getOperatorName());
            template.setModifierId(req.getOperator().getOperatorId());

            isChanged = true;
            save(template);
        } else {
            // XXX: 当update中除id外其他字段都是null时，会出现sql异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(template, "id");
            template.setModifier(req.getOperator().getOperatorName());
            template.setModifierId(req.getOperator().getOperatorId());

            isChanged = nonNullContent && updateById(template);
        }

        if (isChanged) {
            // 模板配置发生实际变化，失效本节点限流缓存并广播给其它节点同步失效
            Optional.ofNullable(entityCoordinateProvider.getIfAvailable())
                    .ifPresent(e -> e.notify(EntityCoordinate.PublishEntity.builder()
                            .entityName(SmsTemplate.class.getSimpleName())
                            .entityKey(template.getCode())
                            .build()));
        }

        SmsTemplateDTO upserted = list(ListReq.builder().id(template.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .template(upserted)
                .build();
    }


    @Override
    public RateLimitedSmsTemplate getRateLimitedByCode(String code) {
        return rateLimitedCache.getUnchecked(code);
    }

    @Override
    public IPage<SmsTemplateDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<SmsTemplate> wrapper = req.toQueryWrapper();
        IPage<SmsTemplate> page = page(PageConverter.toMybatis(req, SmsTemplate.class), wrapper);

        IPage<SmsTemplateDTO> res = page.convert(smsBeanConverter::fromSmsTemplate);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<SmsTemplateDTO> list(ListReq req) {
        QueryWrapper<SmsTemplate> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<SmsTemplateDTO> list = list(wrapper).stream()
                .map(smsBeanConverter::fromSmsTemplate)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    private void assemble(List<SmsTemplateDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        if (!BooleanUtils.isTrue(req.getNeedProvider())) {
            return;
        }
        Set<String> providerCodes = records.stream()
                .flatMap(e -> Optional.ofNullable(e.getProviders()).map(List::stream).orElse(Stream.empty()))
                .map(SmsTemplate.ProviderMeta::getCode)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toSet());
        if (CollectionUtils.isEmpty(providerCodes)) {
            return;
        }
        Map<String, SmsProviderService.SmsProviderDTO> providers = smsProviderService.list(
                        SmsProviderService.ListReq.builder()
                                .codes(providerCodes)
                                .limitSize(200)
                                .build()).stream()
                .collect(Collectors.toMap(SmsProvider::getCode, e -> e, (a, b) -> a));
        records.forEach(e -> e.setProviderMap(providers));
    }
}
