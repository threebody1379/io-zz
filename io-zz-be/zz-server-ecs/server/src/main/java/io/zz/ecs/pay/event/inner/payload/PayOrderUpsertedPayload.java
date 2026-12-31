package io.zz.ecs.pay.event.inner.payload;

import io.zz.ecs.pay.service.PayOrderQueryService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 支付订单变更事件体（建单 / 修改描述字段）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PayOrderUpsertedPayload implements Serializable {
    private PayOrderQueryService.PayOrderDTO newValue;
    private PayOrderQueryService.PayOrderDTO oldValue;
}
