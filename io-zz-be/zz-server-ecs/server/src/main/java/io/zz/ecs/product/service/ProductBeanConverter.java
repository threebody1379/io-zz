package io.zz.ecs.product.service;

import io.zz.ecs.product.entity.Product;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ProductBeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ProductService.ProductDTO fromProduct(Product product);
}
