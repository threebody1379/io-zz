package io.zz.agent.tool.service;

import io.zz.agent.tool.entity.Tool;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * tool 域 Bean 转换器。
 */
@Mapper(componentModel = "spring", implementationName = "ToolBeanConverterImpl")
public interface ToolBeanConverter {

    /**
     * 必须禁用 builder 模式：DTO 带 @SuperBuilder，MapStruct 1.6 默认走 builder 会因
     * getter 推断的属性名与 builder 方法名大小写不匹配而静默丢字段。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    ToolService.ToolDTO fromTool(Tool tool);
}
