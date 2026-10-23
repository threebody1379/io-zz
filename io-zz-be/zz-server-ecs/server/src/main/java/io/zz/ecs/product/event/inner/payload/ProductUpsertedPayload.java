package io.zz.ecs.product.event.inner.payload;

import io.zz.ecs.product.service.ProductService;
import lombok.*;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductUpsertedPayload implements Serializable {
    private ProductService.ProductDTO newValue;
    private ProductService.ProductDTO oldValue;
}
