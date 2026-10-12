package io.zz.infra.captcha.event.inner.payload;

import io.zz.infra.captcha.service.CaptchaService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 验证码记录变更事件：约定携带 newValue / oldValue，便于消费方做变更判断。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CaptchaUpsertedPayload implements Serializable {
    private CaptchaService.CaptchaDTO newValue;
    private CaptchaService.CaptchaDTO oldValue;
}
