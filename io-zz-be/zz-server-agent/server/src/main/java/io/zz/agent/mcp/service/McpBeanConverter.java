package io.zz.agent.mcp.service;

import io.zz.agent.mcp.entity.McpServer;
import io.zz.agent.mcp.entity.McpTool;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * mcp 域 Bean 转换器。
 */
@Mapper(componentModel = "spring", implementationName = "McpBeanConverterImpl")
public interface McpBeanConverter {

    /**
     * 必须禁用 builder 模式：DTO 带 @SuperBuilder，MapStruct 1.6 默认走 builder 会因
     * getter 推断的属性名与 builder 方法名大小写不匹配而静默丢字段。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    McpServerService.McpServerDTO fromMcpServer(McpServer server);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    McpToolService.McpToolDTO fromMcpTool(McpTool tool);
}
