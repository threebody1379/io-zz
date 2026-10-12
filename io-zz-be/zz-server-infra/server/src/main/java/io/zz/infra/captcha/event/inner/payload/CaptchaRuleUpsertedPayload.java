package io.zz.infra.captcha.event.inner.payload;

import io.zz.infra.captcha.service.CaptchaRuleService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 验证码规则变更事件：约定携带 newValue / oldValue，便于消费方做变更判断。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CaptchaRuleUpsertedPayload implements Serializable {
    private CaptchaRuleService.CaptchaRuleDTO newValue;
    private CaptchaRuleService.CaptchaRuleDTO oldValue;
}
