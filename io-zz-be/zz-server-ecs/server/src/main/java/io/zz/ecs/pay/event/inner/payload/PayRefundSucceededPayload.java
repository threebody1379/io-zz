package io.zz.ecs.pay.event.inner.payload;

import io.zz.ecs.pay.service.PayRefundQueryService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 支付退款成功事件体：退款单状态首次推进到 SUCCESS 时广播，供下游（订单退款回写）订阅。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PayRefundSucceededPayload implements Serializable {
    /** 退款成功后的退款单 */
    private PayRefundQueryService.PayRefundDTO refund;
}
