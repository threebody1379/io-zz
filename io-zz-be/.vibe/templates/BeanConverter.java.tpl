package io.zz.infra.xxx.service;

import io.zz.infra.xxx.entity.Xxx;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface BeanConverter {

    /**
     * 必须禁用 builder 模式。
     * <p>
     * XxxDTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 而 sValue 的 getter getSValue() 按 JavaBeans 规则推断属性名为 "SValue"，与 builder 方法 sValue(...)
     * 大小写不匹配，导致字段被静默跳过、转换后为 null。
     * 改用无参构造 + setter 后可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    XxxService.XxxDTO fromXxx(Xxx xxx);
}
