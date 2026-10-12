package io.zz.infra.sms.service;

import io.zz.infra.sms.entity.SmsMsg;
import io.zz.infra.sms.entity.SmsProvider;
import io.zz.infra.sms.entity.SmsTemplate;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring", implementationName = "SmsBeanConverterImpl")
public interface SmsBeanConverter {

    /**
     * 必须禁用 builder 模式。
     * <p>
     * DTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 部分字段（如 templateId）的 getter/setter 推断出的属性名与 builder 方法名大小写不匹配，
     * 会被静默跳过、转换后为 null。改用无参构造 + setter 可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    SmsProviderService.SmsProviderDTO fromSmsProvider(SmsProvider provider);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    SmsTemplateService.SmsTemplateDTO fromSmsTemplate(SmsTemplate template);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    SmsMsgService.SmsMsgDTO fromSmsMsg(SmsMsg msg);
}
