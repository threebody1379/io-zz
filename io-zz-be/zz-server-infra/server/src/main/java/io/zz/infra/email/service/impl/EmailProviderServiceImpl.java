package io.zz.infra.email.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.collect.Maps;
import io.zz.infra.email.dao.EmailProviderMapper;
import io.zz.infra.email.entity.EmailProvider;
import io.zz.infra.email.provider.Provider;
import io.zz.infra.email.service.EmailBeanConverter;
import io.zz.infra.email.service.EmailProviderService;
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
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailProviderServiceImpl extends ServiceImpl<EmailProviderMapper, EmailProvider> implements EmailProviderService {

    private final EmailBeanConverter emailBeanConverter;
    private final ApplicationContext applicationContext;

    private final LoadingCache<String, Map<String, EmailProviderVO>> providerCache = CacheBuilder.newBuilder()
            .expireAfterWrite(Duration.ofHours(10))
            .build(new CacheLoader<>() {
                @Override
                public Map<String, EmailProviderVO> load(String appName) {
                    LambdaQueryWrapper<EmailProvider> query = new QueryWrapper<EmailProvider>()
                            .lambda();
                    List<EmailProviderVO> list = baseMapper.selectList(query).stream()
                            .map(e -> {
                                Provider provider = applicationContext.getBean(e.getBean(), Provider.class);
                                provider.init(e.getConfig());
                                return EmailProviderVO.builder()
                                        .id(e.getId())
                                        .code(e.getCode())
                                        .name(e.getName())
                                        .provider(provider)
                                        .providerConfig(e.getConfig())
                                        .build();
                            })
                            .collect(Collectors.toList());
                    return Maps.uniqueIndex(list, EmailProviderVO::getCode);
                }
            });

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        EmailProvider provider = req.getProvider();
        Zssert.checkNonNull(provider, "邮件供应商不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        EmailProviderDTO exist = Optional.ofNullable(provider.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(EmailProvider::getFeature).orElse(0L);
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

        EmailProviderDTO upserted = list(ListReq.builder().id(provider.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            // 供应商发生实际变化，失效缓存，避免发送时使用旧供应商配置
            // 多节点需要单独处理
            providerCache.invalidateAll();
        }
        return UpsertDTO.builder()
                .provider(upserted)
                .build();
    }

    @Override
    public IPage<EmailProviderDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<EmailProvider> wrapper = req.toQueryWrapper();
        IPage<EmailProvider> page = page(PageConverter.toMybatis(req, EmailProvider.class), wrapper);

        return page.convert(emailBeanConverter::fromEmailProvider);
    }

    @Override
    public List<EmailProviderDTO> list(ListReq req) {
        QueryWrapper<EmailProvider> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(emailBeanConverter::fromEmailProvider)
                .collect(Collectors.toList());
    }

    @Override
    public Optional<EmailProviderVO> getByCode(String code) {
        return Optional.ofNullable(providerCache.getUnchecked(StringUtils.EMPTY).get(code));
    }
}
