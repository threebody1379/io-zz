package io.zz.ecs.product.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.product.dao.ProductItemMapper;
import io.zz.ecs.product.dao.ProductMapper;
import io.zz.ecs.product.entity.Product;
import io.zz.ecs.product.entity.ProductItem;
import io.zz.ecs.product.event.inner.ProductEventCode;
import io.zz.ecs.product.event.inner.payload.ProductUpsertedPayload;
import io.zz.ecs.product.service.ProductBeanConverter;
import io.zz.ecs.product.service.ProductService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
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
public class ProductServiceImpl extends ServiceImpl<ProductMapper, Product> implements ProductService {

    private final EventProducer eventProducer;
    private final ProductBeanConverter beanConverter;
    private final ProductItemMapper productItemMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Product product = req.getProduct();
        Zssert.checkNonNull(product, "商品不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于特性位叠加与事件 oldValue
        ProductDTO exist = Optional.ofNullable(product.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Product::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            product.setFeature(feature);
        }

        boolean isChanged;
        if (product.getId() == null) {
            product.setCreator(req.getOperator().getOperatorName());
            product.setCreatorId(req.getOperator().getOperatorId());
            product.setModifier(req.getOperator().getOperatorName());
            product.setModifierId(req.getOperator().getOperatorId());
            if (product.getOrgId() == null) {
                product.setOrgId(req.getOperator().getOperatorOrgId());
                product.setOrgName(req.getOperator().getOperatorOrgName());
            }
            isChanged = true;
            save(product);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(product, "id");
            product.setModifier(req.getOperator().getOperatorName());
            product.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(product);
        }

        // 子表：新增/更新分两批批量提交，必须在主表落库之后（需要 product.getId()）
        if (!CollectionUtils.isEmpty(req.getItems())) {
            List<ProductItem> inserts = req.getItems().stream().filter(p -> p.getId() == null)
                    .map(e -> e.toBuilder()
                            .creator(req.getOperator().getOperatorName())
                            .creatorId(req.getOperator().getOperatorId())
                            .modifier(req.getOperator().getOperatorName())
                            .modifierId(req.getOperator().getOperatorId())
                            .productId(product.getId())
                            .build())
                    .collect(Collectors.toList());

            if (!CollectionUtils.isEmpty(inserts)) {
                productItemMapper.insert(inserts);
                isChanged = true;
            }

            List<ProductItem> updates = req.getItems().stream().filter(p -> p.getId() != null)
                    .map(e -> {
                        Zssert.check(e.getProductId() == null, ResultCode.INVALID_PARAMS, "ProductId不能修改");
                        return e.toBuilder()
                                .modifier(req.getOperator().getOperatorName())
                                .modifierId(req.getOperator().getOperatorId())
                                .build();
                    })
                    .collect(Collectors.toList());

            if (!CollectionUtils.isEmpty(updates)) {
                productItemMapper.updateById(updates);
                isChanged = true;
            }
        }

        ProductDTO upserted = list(ListReq.builder().id(product.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(ProductEventCode.PRODUCT_UPSERTED,
                    ProductUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .product(upserted)
                .build();
    }

    @Override
    public IPage<ProductDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Product> wrapper = req.toQueryWrapper();
        IPage<Product> page = page(PageConverter.toMybatis(req, Product.class), wrapper);

        IPage<ProductDTO> res = page.convert(beanConverter::fromProduct);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<ProductDTO> list(ListReq req) {
        QueryWrapper<Product> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<ProductDTO> list = list(wrapper).stream()
                .map(beanConverter::fromProduct)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Product.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<ProductDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> productIds = records.stream().map(Product::getId).collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedItems())) {
            Map<Long, List<ProductItem>> items = productItemMapper.selectList(Wrappers.<ProductItem>lambdaQuery()
                            .in(ProductItem::getProductId, productIds)
                            .last("limit 10000")
                            .orderByAsc(ProductItem::getId)).stream()
                    .collect(Collectors.groupingBy(ProductItem::getProductId));
            records.forEach(e -> e.setItems(items.get(e.getId())));
        }
    }
}
