package io.zz.ecs.order.event.inner.payload;

import io.zz.ecs.order.service.OrderAfterSaleService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 售后单变更事件体（建单 / 审核 / 物流 / 退款回写等字段更新）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderAfterSaleUpsertedPayload implements Serializable {
    private OrderAfterSaleService.AfterSaleDTO newValue;
    private OrderAfterSaleService.AfterSaleDTO oldValue;
}
