package io.zz.flow.template.service;

import io.zz.flow.template.entity.Form;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface FormBeanConverter {

    /**
     * 必须禁用 builder 模式。
     * <p>
     * FormDTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 而字段的 getter getXxx() 按 JavaBeans 规则推断属性名，与 builder 方法大小写不匹配，导致字段被静默跳过。
     * 改用无参构造 + setter 后可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    FormService.FormDTO fromForm(Form form);
}
