package io.zz.infra.captcha.service;

import io.zz.infra.captcha.entity.Captcha;
import io.zz.infra.captcha.entity.CaptchaRule;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 注意：implementationName 指定唯一实现类名，避免与其它模块的 MapStruct 实现类冲突。
 */
@Mapper(componentModel = "spring", implementationName = "CaptchaBeanConverterImpl")
public interface CaptchaBeanConverter {

    /**
     * 必须禁用 builder 模式。
     * <p>
     * DTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 部分字段的 getter/setter 推断出的属性名与 builder 方法名大小写不匹配时会被静默跳过、转换后为 null。
     * 改用无参构造 + setter 后可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    CaptchaService.CaptchaDTO fromCaptcha(Captcha captcha);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    CaptchaRuleService.CaptchaRuleDTO fromCaptchaRule(CaptchaRule captchaRule);
}
