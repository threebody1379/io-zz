package io.zz.ecs.goods.service;

import io.zz.ecs.goods.entity.Attr;
import io.zz.ecs.goods.entity.Category;
import io.zz.ecs.goods.entity.Spu;
import io.zz.ecs.goods.entity.SpuSku;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 商品中心统一的对象转换器（分类 / 属性 / SPU / 销售 SKU）。
 *
 * <p>必须禁用 builder 模式：DTO 带 @SuperBuilder 时 MapStruct 1.6 会走 builder，
 * 部分字段 getter 的 JavaBeans 属性名与 builder 方法大小写不匹配会被静默跳过。
 * implementationName 避免与其它 BeanConverter 的 MapStruct 实现 bean 名冲突。
 */
@Mapper(componentModel = "spring", implementationName = "GoodsBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    CategoryService.CategoryDTO fromCategory(Category category);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    CategoryService.CategoryTreeNodeDTO categoryToTreeNode(Category category);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    AttrService.AttrDTO fromAttr(Attr attr);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    SpuService.SpuDTO fromSpu(Spu spu);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    SpuSkuService.SpuSkuDTO fromSpuSku(SpuSku spuSku);
}
