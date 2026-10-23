package io.zz.ecs.category.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.category.dao.CategoryMapper;
import io.zz.ecs.category.entity.Category;
import io.zz.ecs.category.event.inner.CategoryEventCode;
import io.zz.ecs.category.event.inner.payload.CategoryUpsertedPayload;
import io.zz.ecs.category.service.CategoryBeanConverter;
import io.zz.ecs.category.service.CategoryService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CategoryServiceImpl extends ServiceImpl<CategoryMapper, Category> implements CategoryService {

    private final EventProducer eventProducer;
    private final CategoryBeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Category category = req.getCategory();
        Zssert.checkNonNull(category, "分类不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        CategoryDTO exist = Optional.ofNullable(category.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Category::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            category.setFeature(feature);
        }

        boolean isChanged;
        if (category.getId() == null) {
            category.setCreator(req.getOperator().getOperatorName());
            category.setCreatorId(req.getOperator().getOperatorId());
            category.setModifier(req.getOperator().getOperatorName());
            category.setModifierId(req.getOperator().getOperatorId());
            if (category.getOrgId() == null) {
                category.setOrgId(req.getOperator().getOperatorOrgId());
                category.setOrgName(req.getOperator().getOperatorOrgName());
            }
            isChanged = true;
            save(category);
        } else {
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(category, "id");
            category.setModifier(req.getOperator().getOperatorName());
            category.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(category);
        }

        CategoryDTO upserted = list(ListReq.builder().id(category.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(CategoryEventCode.CATEGORY_UPSERTED,
                    CategoryUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .category(upserted)
                .build();
    }

    @Override
    public IPage<CategoryDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("sort__ASC", "id__ASC"));
        }
        QueryWrapper<Category> wrapper = req.toQueryWrapper();
        IPage<Category> page = page(PageConverter.toMybatis(req, Category.class), wrapper);

        IPage<CategoryDTO> res = page.convert(beanConverter::fromCategory);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<CategoryDTO> list(ListReq req) {
        QueryWrapper<Category> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<CategoryDTO> list = list(wrapper).stream()
                .map(beanConverter::fromCategory)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Category.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    private void assemble(List<CategoryDTO> records, ListReq req) {
        // category 无关联子表，无需组装
    }
}
