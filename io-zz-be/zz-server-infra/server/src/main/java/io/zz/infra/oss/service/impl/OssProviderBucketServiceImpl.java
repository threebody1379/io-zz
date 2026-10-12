package io.zz.infra.oss.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.oss.dao.OssProviderBucketMapper;
import io.zz.infra.oss.dao.OssProviderMapper;
import io.zz.infra.oss.entity.OssProvider;
import io.zz.infra.oss.entity.OssProviderBucket;
import io.zz.infra.oss.event.inner.OssEventCode;
import io.zz.infra.oss.event.inner.payload.OssProviderBucketUpsertedPayload;
import io.zz.infra.oss.service.OssBeanConverter;
import io.zz.infra.oss.service.OssProviderBucketService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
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
public class OssProviderBucketServiceImpl extends ServiceImpl<OssProviderBucketMapper, OssProviderBucket> implements OssProviderBucketService {

    private final EventProducer eventProducer;
    private final OssBeanConverter ossBeanConverter;
    private final OssProviderMapper ossProviderMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        OssProviderBucket bucket = req.getBucket();
        Zssert.checkNonNull(bucket, "桶配置不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于事件 oldValue
        OssProviderBucketDTO exist = Optional.ofNullable(bucket.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        // 特性位：在旧值基础上叠加本次的 enable/disable
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(OssProviderBucket::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            bucket.setFeature(feature);
        }

        boolean isChanged;
        if (bucket.getId() == null) {
            Zssert.checkNonNull(bucket.getProviderId(), "所属服务商不能为空");
            Zssert.checkStringNotEmpty(bucket.getAlias(), "桶别名不能为空");
            Zssert.checkStringNotEmpty(bucket.getName(), "桶名称不能为空");

            // 所属服务商必须存在
            Zssert.isTrue(ossProviderMapper.selectCount(Wrappers.<OssProvider>lambdaQuery()
                            .eq(OssProvider::getId, bucket.getProviderId())
                            .last("limit 1")) > 0,
                    ResultCode.INVALID_PARAMS, "服务商不存在");
            // 同服务商下别名唯一（排除自身）
            if (StringUtils.isNotBlank(bucket.getAlias())) {
                long cnt = count(Wrappers.<OssProviderBucket>lambdaQuery()
                        .eq(OssProviderBucket::getProviderId, bucket.getProviderId())
                        .eq(OssProviderBucket::getAlias, bucket.getAlias()));
                Zssert.isTrue(cnt == 0, ResultCode.INVALID_PARAMS, "同服务商下桶别名已存在");
            }

            bucket.setCreator(req.getOperator().getOperatorName());
            bucket.setCreatorId(req.getOperator().getOperatorId());
            bucket.setModifier(req.getOperator().getOperatorName());
            bucket.setModifierId(req.getOperator().getOperatorId());

            isChanged = true;
            save(bucket);
        } else {
            Zssert.check(exist != null, ResultCode.ENTITY_NOT_FOUND, "桶配置不存在");
            // 已存在的桶不允许改挂到别的服务商下
            Zssert.check(bucket.getProviderId() == null || bucket.getProviderId().equals(exist.getProviderId()),
                    ResultCode.INVALID_PARAMS, "桶所属服务商不能修改");
            // 别名变更时，校验同服务商下唯一（排除自身）
            if (StringUtils.isNotBlank(bucket.getAlias())) {
                long cnt = count(Wrappers.<OssProviderBucket>lambdaQuery()
                        .eq(OssProviderBucket::getProviderId, exist.getProviderId())
                        .eq(OssProviderBucket::getAlias, bucket.getAlias())
                        .ne(OssProviderBucket::getId, bucket.getId()));
                Zssert.isTrue(cnt == 0, ResultCode.INVALID_PARAMS, "同服务商下桶别名已存在");
            }

            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(bucket, "id");
            bucket.setModifier(req.getOperator().getOperatorName());
            bucket.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(bucket);
        }

        OssProviderBucketDTO upserted = list(ListReq.builder().id(bucket.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(OssEventCode.OSS_PROVIDER_BUCKET_UPSERTED,
                    OssProviderBucketUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .bucket(upserted)
                .build();
    }

    @Override
    public IPage<OssProviderBucketDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("priority__ASC", "id__ASC"));
        }
        QueryWrapper<OssProviderBucket> wrapper = req.toQueryWrapper();
        IPage<OssProviderBucket> page = page(PageConverter.toMybatis(req, OssProviderBucket.class), wrapper);

        return page.convert(ossBeanConverter::fromOssProviderBucket);
    }

    @Override
    public List<OssProviderBucketDTO> list(ListReq req) {
        QueryWrapper<OssProviderBucket> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(ossBeanConverter::fromOssProviderBucket)
                .collect(Collectors.toList());
    }
}
