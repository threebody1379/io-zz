package io.zz.ecs.cart.event.inner.payload;

import io.zz.ecs.cart.service.CartItemService;
import lombok.*;

import java.io.Serializable;

/**
 * 事件体：必须 implements Serializable，四件套注解缺一不可（反序列化依赖无参构造）。
 * 约定携带 newValue / oldValue，便于消费方做变更判断。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CartItemUpsertedPayload implements Serializable {
    private CartItemService.CartItemDTO newValue;
    private CartItemService.CartItemDTO oldValue;
}
