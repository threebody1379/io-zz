package io.zz.ecs.goods.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.goods.dao.BrandMapper;
import io.zz.ecs.goods.entity.Brand;
import io.zz.ecs.goods.service.BeanConverter;
import io.zz.ecs.goods.service.BrandService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 品牌维护：code 唯一且创建后不可变；firstLetter 未传时取名称首字母大写。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BrandServiceImpl extends ServiceImpl<BrandMapper, Brand> implements BrandService {

    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Brand brand = req.getBrand();
        Zssert.checkNonNull(brand, "品牌不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(brand.getName(), "品牌名称不能为空");

        // 旧值：用于编码保持不可变
        BrandDTO exist = Optional.ofNullable(brand.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (brand.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "品牌不存在");
        }

        // 首字母：未传取名称首字母大写
        if (StringUtils.isBlank(brand.getFirstLetter())) {
            brand.setFirstLetter(StringUtils.left(brand.getName(), 1).toUpperCase());
        } else {
            brand.setFirstLetter(brand.getFirstLetter().toUpperCase());
        }

        if (brand.getId() == null) {
            // 编码：唯一；不传由系统生成
            if (brand.getCode() != null) {
                Zssert.check(count(Wrappers.<Brand>lambdaQuery()
                        .eq(Brand::getCode, brand.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "品牌编码[{}]已存在", brand.getCode());
            } else {
                brand.setCode(IdWorker.getIdStr(Brand.class));
            }
            if (brand.getPriority() == null) {
                brand.setPriority(0);
            }
            if (brand.getStatus() == null) {
                brand.setStatus(EnableEnum.ENABLE);
            }
            brand.setCreator(req.getOperator().getOperatorName());
            brand.setCreatorId(req.getOperator().getOperatorId());
            brand.setModifier(req.getOperator().getOperatorName());
            brand.setModifierId(req.getOperator().getOperatorId());
            save(brand);
        } else {
            // 编码创建后不可变（同表单约定）
            brand.setCode(exist.getCode());
            brand.setModifier(req.getOperator().getOperatorName());
            brand.setModifierId(req.getOperator().getOperatorId());
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            if (MybatisPlusHelper.nonNullContent(brand, "id")) {
                updateById(brand);
            }
        }

        BrandDTO upserted = list(ListReq.builder().id(brand.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .brand(upserted)
                .build();
    }

    @Override
    public IPage<BrandDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Brand> wrapper = req.toQueryWrapper();
        IPage<Brand> page = page(PageConverter.toMybatis(req, Brand.class), wrapper);
        return page.convert(beanConverter::fromBrand);
    }

    @Override
    public List<BrandDTO> list(ListReq req) {
        QueryWrapper<Brand> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromBrand)
                .collect(Collectors.toList());
    }

    /**
     * 聚合统计：只读，不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Brand.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }
}
