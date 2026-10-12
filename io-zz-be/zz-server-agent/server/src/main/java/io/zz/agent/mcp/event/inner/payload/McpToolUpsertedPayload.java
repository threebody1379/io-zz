package io.zz.agent.mcp.event.inner.payload;

import io.zz.agent.mcp.service.McpToolService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 事件体：必须 implements Serializable，四件套注解缺一不可（反序列化依赖无参构造）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpToolUpsertedPayload implements Serializable {
    private McpToolService.McpToolDTO newValue;
    private McpToolService.McpToolDTO oldValue;
}
