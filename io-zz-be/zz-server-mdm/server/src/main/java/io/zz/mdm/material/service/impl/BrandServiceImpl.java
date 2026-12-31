package io.zz.mdm.material.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.material.dao.BrandMapper;
import io.zz.mdm.material.dao.MaterialMapper;
import io.zz.mdm.material.dao.SkuMapper;
import io.zz.mdm.material.entity.Brand;
import io.zz.mdm.material.entity.Material;
import io.zz.mdm.material.entity.Sku;
import io.zz.mdm.material.event.inner.MdmEventCode;
import io.zz.mdm.material.event.inner.payload.BrandUpsertedPayload;
import io.zz.mdm.material.service.BeanConverter;
import io.zz.mdm.material.service.BrandService;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class BrandServiceImpl extends ServiceImpl<BrandMapper, Brand> implements BrandService {

    private static final Set<String> BRAND_NULLABLE_FIELDS = Set.of("remark");

    private final BeanConverter beanConverter;
    private final SeqnoClient seqnoClient;
    private final MaterialMapper materialMapper;
    private final SkuMapper skuMapper;
    private final EventProducer eventProducer;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Brand brand = req.getBrand();
        Zssert.checkNonNull(brand, "品牌不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(brand.getName(), ResultCode.INVALID_PARAMS, "品牌名称不能为空");
        brand.setName(brand.getName().trim());

        BrandDTO exist = brand.getId() == null ? null
                : list(ListReq.builder().id(brand.getId()).build()).stream().findFirst().orElse(null);
        Zssert.check(brand.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "品牌不存在");
        // 必须在回填 code / modifier 之前判定
        boolean nonNullContent = exist != null && MybatisPlusHelper.nonNullContent(brand, "id", "version");

        List<String> nullFields = req.getUpdateNullFields() == null
                ? new ArrayList<>() : new ArrayList<>(req.getUpdateNullFields());
        req.setUpdateNullFields(nullFields);
        if (brand.getRemark() != null && StringUtils.isBlank(brand.getRemark())) {
            brand.setRemark(null);
            if (exist != null && !nullFields.contains("remark")) {
                nullFields.add("remark");
            }
        } else if (brand.getRemark() != null) {
            brand.setRemark(brand.getRemark().trim());
        }
        boolean nullPayload = !nullFields.isEmpty();

        EnableEnum targetStatus = Optional.ofNullable(brand.getStatus())
                .orElse(exist == null ? EnableEnum.ENABLE : exist.getStatus());
        brand.setStatus(targetStatus);
        if (exist != null && targetStatus == EnableEnum.DISABLE) {
            Zssert.check(materialMapper.selectCount(Wrappers.<Material>lambdaQuery()
                            .eq(Material::getBrandId, exist.getId())
                            .eq(Material::getStatus, EnableEnum.ENABLE)) == 0,
                    ResultCode.INVALID_PARAMS, "品牌已被启用物料引用，不能禁用");
            Zssert.check(skuMapper.selectCount(Wrappers.<Sku>lambdaQuery()
                            .eq(Sku::getBrandId, exist.getId())
                            .eq(Sku::getStatus, EnableEnum.ENABLE)) == 0,
                    ResultCode.INVALID_PARAMS, "品牌已被启用SKU引用，不能禁用");
        }

        BrandDTO before = exist;
        boolean isChanged;
        if (exist == null) {
            if (StringUtils.isBlank(brand.getCode())) {
                brand.setCode(seqnoClient.next(Brand.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<Brand>lambdaQuery().eq(Brand::getCode, brand.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "品牌编码[{}]已存在", brand.getCode());
            brand.setVersion(null);
            brand.setCreator(req.getOperator().getOperatorName());
            brand.setCreatorId(req.getOperator().getOperatorId());
            brand.setModifier(req.getOperator().getOperatorName());
            brand.setModifierId(req.getOperator().getOperatorId());
            try {
                save(brand);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("品牌编码[{}]已存在", brand.getCode());
            }
            isChanged = true;
        } else {
            Zssert.checkNonNull(brand.getVersion(), ResultCode.INVALID_PARAMS,
                    "更新品牌必须携带version（列表/详情返回的乐观锁版本号）");
            if (nonNullContent || nullPayload) {
                boolean locked = update(Wrappers.<Brand>lambdaUpdate()
                        .eq(Brand::getId, brand.getId())
                        .eq(Brand::getVersion, brand.getVersion())
                        .set(Brand::getVersion, brand.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "品牌已被他人修改，请刷新后重试");
            }
            brand.setVersion(null);
            brand.setCode(exist.getCode());
            brand.setModifier(req.getOperator().getOperatorName());
            brand.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(brand);
            if (nullPayload) {
                UpdateWrapper<Brand> nullUpdater = Wrappers.<Brand>update().eq("id", brand.getId());
                nullFields.forEach(field -> {
                    Zssert.check(BRAND_NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Brand.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        BrandDTO upserted = list(ListReq.builder().id(brand.getId()).build()).stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged && !Objects.equals(before, upserted)) {
            eventProducer.send(MdmEventCode.BRAND_UPSERTED, BrandUpsertedPayload.builder()
                    .newValue(upserted)
                    .oldValue(before)
                    .operator(req.getOperator())
                    .build());
        }
        return UpsertDTO.builder().brand(upserted).build();
    }

    @Override
    public IPage<BrandDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        return page(PageConverter.toMybatis(req, Brand.class), req.toQueryWrapper())
                .convert(beanConverter::fromBrand);
    }

    @Override
    public List<BrandDTO> list(ListReq req) {
        QueryWrapper<Brand> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        return list(wrapper).stream().map(beanConverter::fromBrand).toList();
    }
}
