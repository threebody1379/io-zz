package io.zz.infra.email.service;

import io.zz.infra.email.entity.EmailLog;
import io.zz.infra.email.entity.EmailProvider;
import io.zz.infra.email.entity.EmailRule;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring", implementationName = "EmailBeanConverterImpl")
public interface EmailBeanConverter {

    /**
     * 必须禁用 builder 模式。
     * <p>
     * DTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 部分字段（如 ruleId）的 getter/setter 推断出的属性名与 builder 方法名大小写不匹配，
     * 会被静默跳过、转换后为 null。改用无参构造 + setter 可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    EmailProviderService.EmailProviderDTO fromEmailProvider(EmailProvider provider);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    EmailRuleService.EmailRuleDTO fromEmailRule(EmailRule rule);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    EmailLogService.EmailLogDTO fromEmailLog(EmailLog log);
}
