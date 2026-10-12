package io.zz.agent.mcp.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 事件码。事件名小写中划线，常量名大写下划线 + 语义后缀（_UPSERTED / _DELETED / _STATUS_CHANGED）。
 * 跨服务事件放到 event/outer/ 下。
 */
@Getter
@AllArgsConstructor
public enum McpEventCode implements IEventCode {
    MCP_SERVER_UPSERTED("mcp-server-upserted", "MCP服务器变更"),
    MCP_TOOL_UPSERTED("mcp-tool-upserted", "MCP工具变更"),
    ;

    private final String eventName;
    private final String desc;
}
