package io.zz.ecs.cart.service;

import io.zz.ecs.cart.entity.CartItem;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface BeanConverter {

    /**
     * 必须禁用 builder 模式。
     * <p>
     * CartItemDTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 而 feature 的 getter getFeature() 按 JavaBeans 规则推断属性名为 "Feature"，与 builder 方法 feature(...)
     * 大小写不匹配，导致字段被静默跳过、转换后为 null。改用无参构造 + setter 后可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    CartItemService.CartItemDTO fromCartItem(CartItem cartItem);
}
