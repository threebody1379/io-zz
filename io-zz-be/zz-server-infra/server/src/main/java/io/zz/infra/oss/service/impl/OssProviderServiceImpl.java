package io.zz.infra.oss.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import io.zz.infra.oss.api.OssApi;
import io.zz.infra.oss.dao.OssProviderBucketMapper;
import io.zz.infra.oss.dao.OssProviderMapper;
import io.zz.infra.oss.entity.OssProvider;
import io.zz.infra.oss.entity.OssProviderBucket;
import io.zz.infra.oss.event.inner.OssEventCode;
import io.zz.infra.oss.event.inner.payload.OssProviderUpsertedPayload;
import io.zz.infra.oss.provider.StorageProvider;
import io.zz.infra.oss.service.OssBeanConverter;
import io.zz.infra.oss.service.OssProviderService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class OssProviderServiceImpl extends ServiceImpl<OssProviderMapper, OssProvider> implements OssProviderService {

    private final EventProducer eventProducer;
    private final OssBeanConverter ossBeanConverter;
    private final OssProviderBucketMapper ossProviderBucketMapper;
    private final ApplicationContext applicationContext;

    private final LoadingCache<String, List<OssProviderVO>> providerCache = CacheBuilder.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(10))
            .maximumSize(10)
            .build(new CacheLoader<>() {
                @Override
                public List<OssProviderVO> load(String key) {
                    return list(ListReq.builder()
                            .needBuckets(true)
                            .status(EnableEnum.ENABLE)
                            .build()).stream()
                            .flatMap(p -> {
                                OssProvider.OssProviderConfig providerConfig = OssProvider.PROVIDER_CONFIG.get(p.getType());
                                StorageProvider bean = applicationContext.getBean(providerConfig.getStorageProviderClass());
                                bean.init(p.getEndpoint(), p.getConfig());

                                return p.getBuckets().stream()
                                        .filter(b -> b.getStatus() == EnableEnum.ENABLE)
                                        .map(b -> OssProviderVO.builder()
                                                .providerId(p.getId())
                                                .type(p.getType())
                                                .endpoint(p.getEndpoint())
                                                .config(p.getConfig())
                                                .providerPriority(p.getPriority())
                                                .features(p.getFeatures())
                                                .bucketId(b.getId())
                                                .bucketName(b.getName())
                                                .bucketAlias(b.getAlias())
                                                .allowSuffix(b.getAllowSuffix())
                                                .forbiddenSuffix(b.getForbiddenSuffix())
                                                .limitFileSize(b.getLimitFileSize())
                                                .alcType(b.getAlcType())
                                                .providerBucketPriority(b.getPriority())
                                                .bucketFeatures(BitMask.getEnabledBitMasks(
                                                        OssProviderBucket.Feature.values(), b.getFeature()))
                                                .provider(bean)
                                                .url(Strings.CS.appendIfMissing(p.getEndpoint(), "/")
                                                        + Strings.CS.appendIfMissing(b.getName(), "/"))
                                                .build());
                            })
                            .toList();
                }
            });

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        OssProvider provider = req.getProvider();
        Zssert.checkNonNull(provider, "服务商配置不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于事件 oldValue
        OssProviderDTO exist = Optional.ofNullable(provider.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        // 同一种类型的服务商只维护一份配置（type 变更/新增时，排除自身）
        if (provider.getType() != null) {
            long cnt = count(Wrappers.<OssProvider>lambdaQuery()
                    .eq(OssProvider::getType, provider.getType())
                    .ne(provider.getId() != null, OssProvider::getId, provider.getId()));
            Zssert.isTrue(cnt == 0, ResultCode.INVALID_PARAMS, "该类型的服务商已存在");
        }

        // 配置按服务商类型结构化存放，落库前校验结构（更新时若未传类型，沿用旧值的类型）
        OssApi.OssProviderType configType = Optional.ofNullable(provider.getType())
                .orElseGet(() -> Optional.ofNullable(exist).map(OssProvider::getType).orElse(null));
        if (configType != null && !CollectionUtils.isEmpty(provider.getConfig())) {
            OssProvider.OssProviderConfig providerConfig = OssProvider.PROVIDER_CONFIG.get(configType);
            Class<?> configClazz = providerConfig == null ? null : providerConfig.getConfigClass();
            boolean valid;
            try {
                if (configClazz != null) {
                    JsonUtil.convert(provider.getConfig(), configClazz);
                }
                valid = true;
            } catch (Exception e) {
                log.warn("oss provider config invalid, type={}, config={}", configType, provider.getConfig(), e);
                valid = false;
            }
            Zssert.isTrue(valid, ResultCode.INVALID_PARAMS, "服务商配置格式不正确");
        }

        // 特性位：在旧值基础上叠加本次的 enable/disable
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(OssProvider::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            provider.setFeature(feature);
        }

        boolean isChanged;
        if (provider.getId() == null) {
            Zssert.checkNonNull(provider.getType(), "服务商类型不能为空");
            provider.setCreator(req.getOperator().getOperatorName());
            provider.setCreatorId(req.getOperator().getOperatorId());
            provider.setModifier(req.getOperator().getOperatorName());
            provider.setModifierId(req.getOperator().getOperatorId());

            isChanged = true;
            save(provider);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(provider, "id");
            provider.setModifier(req.getOperator().getOperatorName());
            provider.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(provider);
        }

        OssProviderDTO upserted = list(ListReq.builder().id(provider.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(OssEventCode.OSS_PROVIDER_UPSERTED,
                    OssProviderUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .provider(upserted)
                .build();
    }

    @Override
    public OssProviderVO getSuitableProvider(String bucketAlias, OssApi.OssProviderType type) {
        List<OssProviderVO> all = providerCache.getUnchecked(StringUtils.EMPTY);

        // 1. 指定桶别名：直接按别名匹配（可结合 type 收窄），取桶优先级最小者
        if (StringUtils.isNotBlank(bucketAlias)) {
            return all.stream()
                    .filter(v -> bucketAlias.equals(v.getBucketAlias()))
                    .filter(v -> type == null || v.getType() == type)
                    .min(Comparator.comparing(OssProviderVO::getProviderBucketPriority))
                    .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("找不到桶：" + bucketAlias));
        }

        // 2. 仅指定类型：取该类型下默认桶（DEFAULT 特征），按桶优先级最小
        if (type != null) {
            return all.stream()
                    .filter(v -> v.getType() == type)
                    .filter(v -> v.getBucketFeatures().contains(OssProviderBucket.Feature.DEFAULT))
                    .min(Comparator.comparing(OssProviderVO::getProviderBucketPriority))
                    .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("类型 " + type + " 下找不到默认桶"));
        }

        // 3. 都未指定：取默认服务商（provider 优先级最小）的默认桶
        OssApi.OssProviderType defaultType = all.stream()
                .filter(v -> v.getFeatures().contains(OssProvider.Feature.DEFAULT))
                .min(Comparator.comparing(OssProviderVO::getProviderPriority))
                .map(OssProviderVO::getType)
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("没有默认供应商"));
        return all.stream()
                .filter(v -> v.getType() == defaultType)
                .filter(v -> v.getBucketFeatures().contains(OssProviderBucket.Feature.DEFAULT))
                .min(Comparator.comparing(OssProviderVO::getProviderBucketPriority))
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("默认供应商 " + defaultType + " 下找不到默认桶"));
    }

    @Override
    public Map<Long, OssProviderVO> getByBucketIds(Set<Long> bucketIds) {
        List<OssProviderVO> all = providerCache.getUnchecked(StringUtils.EMPTY);
        return all.stream()
                .filter(p -> bucketIds.contains(p.getBucketId()))
                .collect(Collectors.toMap(OssProviderVO::getBucketId, Function.identity()));
    }

    @Override
    public IPage<OssProviderDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<OssProvider> wrapper = req.toQueryWrapper();
        IPage<OssProvider> page = page(PageConverter.toMybatis(req, OssProvider.class), wrapper);
        IPage<OssProviderDTO> res = page.convert(ossBeanConverter::fromOssProvider);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<OssProviderDTO> list(ListReq req) {
        QueryWrapper<OssProvider> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<OssProviderDTO> list = list(wrapper).stream()
                .map(ossBeanConverter::fromOssProvider)
                .collect(Collectors.toList());
        assemble(list, req);
        return list;
    }

    private void assemble(List<OssProviderDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> providerIds = records.stream().map(OssProviderDTO::getId).collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedBuckets())) {
            Map<Long, List<OssProviderBucket>> buckets = ossProviderBucketMapper.selectList(Wrappers.<OssProviderBucket>lambdaQuery()
                            .in(OssProviderBucket::getProviderId, providerIds)
                            .last("limit 10000")
                            .orderByAsc(OssProviderBucket::getPriority)
                            .orderByAsc(OssProviderBucket::getId)).stream()
                    .collect(Collectors.groupingBy(OssProviderBucket::getProviderId));
            records.forEach(e -> e.setBuckets(buckets.get(e.getId())));
        }
    }

}
