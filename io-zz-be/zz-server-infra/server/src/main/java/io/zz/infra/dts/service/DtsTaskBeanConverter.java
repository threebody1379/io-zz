package io.zz.infra.dts.service;

import io.zz.infra.dts.entity.DtsTask;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface DtsTaskBeanConverter {

    /**
     * 必须禁用 builder 模式。
     * <p>
     * DtsTaskDTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 而实体字段的 getter（如 getType()）按 JavaBeans 规则推断属性名，与 builder 方法大小写不匹配时字段会被静默跳过。
     * 改用无参构造 + setter 后可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    DtsTaskService.DtsTaskDTO fromDtsTask(DtsTask dtsTask);
}
