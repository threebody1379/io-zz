package io.zz.infra.sms.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.collect.Maps;
import io.zz.infra.sms.dao.SmsProviderMapper;
import io.zz.infra.sms.entity.SmsProvider;
import io.zz.infra.sms.provider.SenderProvider;
import io.zz.infra.sms.service.SmsBeanConverter;
import io.zz.infra.sms.service.SmsProviderService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SmsProviderServiceImpl extends ServiceImpl<SmsProviderMapper, SmsProvider> implements SmsProviderService {

    private final SmsBeanConverter smsBeanConverter;
    private final ApplicationContext applicationContext;

    /**
     * 供应商缓存：code -> 供应商（含可用的 Provider 实例）
     */
    private final LoadingCache<String, Map<String, SmsProviderService.SmsProviderVO>> providerCache = CacheBuilder.newBuilder()
            .expireAfterWrite(Duration.ofHours(10))
            .build(new CacheLoader<>() {
                @Override
                public Map<String, SmsProviderService.SmsProviderVO> load(String key) {
                    List<SmsProviderService.SmsProviderVO> list = list().stream()
                            .map(e -> {
                                SmsProvider.SmsProviderConfig providerConfig = SmsProvider.PROVIDER_CONFIG.get(e.getType());
                                if (providerConfig == null) {
                                    log.warn("忽略不支持的短信供应商类型: code={}, type={}", e.getCode(), e.getType());
                                    return null;
                                }
                                SenderProvider provider = applicationContext.getBean(providerConfig.getProviderClass());
                                provider.init(e.getConfig());
                                return SmsProviderService.SmsProviderVO.builder()
                                        .id(e.getId())
                                        .code(e.getCode())
                                        .name(e.getName())
                                        .type(e.getType())
                                        .provider(provider)
                                        .providerConfig(e.getConfig())
                                        .build();
                            })
                            .filter(Objects::nonNull)
                            .collect(Collectors.toList());
                    return Maps.uniqueIndex(list, SmsProviderService.SmsProviderVO::getCode);
                }
            });

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        SmsProvider provider = req.getProvider();
        Zssert.checkNonNull(provider, "短信供应商不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于特性位叠加
        SmsProviderDTO exist = Optional.ofNullable(provider.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(SmsProvider::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            provider.setFeature(feature);
        }

        boolean isChanged;
        if (provider.getId() == null) {
            Zssert.checkStringNotEmpty(provider.getCode(), "供应商编码不能为空");

            provider.setCreator(req.getOperator().getOperatorName());
            provider.setCreatorId(req.getOperator().getOperatorId());
            provider.setModifier(req.getOperator().getOperatorName());
            provider.setModifierId(req.getOperator().getOperatorId());

            isChanged = true;
            save(provider);
        } else {
            // XXX: 当update中除id外其他字段都是null时，会出现sql异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(provider, "id");
            provider.setModifier(req.getOperator().getOperatorName());
            provider.setModifierId(req.getOperator().getOperatorId());

            isChanged = nonNullContent && updateById(provider);
        }

        if (isChanged) {
            // 供应商配置发生实际变化，失效缓存
            providerCache.invalidateAll();
        }

        SmsProviderDTO upserted = list(ListReq.builder().id(provider.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .provider(upserted)
                .build();
    }

    @Override
    public Optional<SmsProviderService.SmsProviderVO> getByCode(String code) {
        return Optional.ofNullable(providerCache.getUnchecked(StringUtils.EMPTY).get(code));
    }

    @Override
    public IPage<SmsProviderDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<SmsProvider> wrapper = req.toQueryWrapper();
        IPage<SmsProvider> page = page(PageConverter.toMybatis(req, SmsProvider.class), wrapper);

        return page.convert(smsBeanConverter::fromSmsProvider);
    }

    @Override
    public List<SmsProviderDTO> list(ListReq req) {
        QueryWrapper<SmsProvider> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(smsBeanConverter::fromSmsProvider)
                .collect(Collectors.toList());
    }
}
