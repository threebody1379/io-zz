package io.zz.ecs.pay.event.inner.payload;

import io.zz.ecs.pay.service.PayRefundQueryService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 支付退款单变更事件体（创建退款单 / 修改描述字段）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PayRefundUpsertedPayload implements Serializable {
    private PayRefundQueryService.PayRefundDTO newValue;
    private PayRefundQueryService.PayRefundDTO oldValue;
}
