package io.zz.ecs.order.event.inner.payload;

import io.zz.ecs.order.service.OrderService;
import lombok.*;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderUpsertedPayload implements Serializable {
    private OrderService.OrderDTO newValue;
    private OrderService.OrderDTO oldValue;
}
