package io.zz.ecs.goods.service;

import io.zz.ecs.goods.entity.Attr;
import io.zz.ecs.goods.entity.Brand;
import io.zz.ecs.goods.entity.Category;
import io.zz.ecs.goods.entity.Sku;
import io.zz.ecs.goods.entity.Spu;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 商品中心统一的对象转换器（分类 / 品牌共用）。
 * <p>
 * 必须禁用 builder 模式。
 * DTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
 * 部分字段 getter 按 JavaBeans 规则推断的属性名与 builder 方法大小写不匹配，字段会被静默跳过。
 * 改用无参构造 + setter 后可正常映射。
 * <p>
 * 注意：implementationName 指定唯一实现类名，避免与同应用内其它 BeanConverter 的
 * MapStruct 实现类（Spring bean 名）冲突。
 */
@Mapper(componentModel = "spring", implementationName = "GoodsBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    CategoryService.CategoryDTO fromCategory(Category category);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    CategoryService.CategoryTreeNodeDTO categoryToTreeNode(Category category);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    BrandService.BrandDTO fromBrand(Brand brand);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    AttrService.AttrDTO fromAttr(Attr attr);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    SpuService.SpuDTO fromSpu(Spu spu);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    SkuService.SkuDTO fromSku(Sku sku);

    /** SPU 详情内嵌的 SKU 摘要（needSku=true 时使用） */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    SpuService.SpuSkuDTO fromSpuSku(Sku sku);
}
