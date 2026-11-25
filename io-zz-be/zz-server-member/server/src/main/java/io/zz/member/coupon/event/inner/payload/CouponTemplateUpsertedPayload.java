package io.zz.member.coupon.event.inner.payload;

import io.zz.member.coupon.service.CouponTemplateService;
import io.zz.support.common.web.WebOperator;
import lombok.*;

import java.io.Serializable;

/**
 * 优惠券模板变更事件体：四件套注解齐全，payload 内带 eventId 供日志 handler 幂等去重。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CouponTemplateUpsertedPayload implements Serializable {
    private CouponTemplateService.CouponTemplateDTO newValue;
    private CouponTemplateService.CouponTemplateDTO oldValue;
    private WebOperator operator;
    private String scene;
    private String eventId;
}
