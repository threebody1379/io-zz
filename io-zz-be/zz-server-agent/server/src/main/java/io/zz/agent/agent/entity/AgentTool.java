package io.zz.agent.agent.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 智能体-工具关联表（子表）：一个智能体可挂多个本地内置工具（INNER）与多个 MCP 工具（MCP）。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "agent_tool", autoResultMap = true)
public class AgentTool extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属智能体 {@link AgentDsl#getId()}
     */
    private Long agentId;

    /**
     * 工具来源
     */
    private Type type;

    /**
     * 工具名：INNER 为本地 {@code @Tool} 方法名（ToolCallback.name）；MCP 为 {@code mcp_tool.name}。
     * <p>
     * MCP 时冗余存名称，便于列表展示与"按工具名授权/过滤"，不用回表。
     */
    private String toolName;

    /**
     * MCP 工具 id（{@code mcp_tool.id}）；INNER / TOOL 类型为空。
     * <p>
     * 之所以显式存 id 而不是把 id 塞进 {@code toolName} 字符串：类型安全，且便于按工具反查授权的智能体。
     */
    private Long mcpToolId;

    /**
     * 自定义工具 id（{@code tool.id}）；INNER / MCP 类型为空。
     * <p>
     * 指向用户自定义工具（目前仅 HTTP 类型），运行期由 {@code ToolService} 按 id 取出
     * {@link org.springframework.ai.tool.ToolCallback} 下发，逻辑与 MCP 一致：装配失败仅告警跳过。
     */
    private Long toolId;

    /**
     * 优先级，越小越优先
     */
    private Integer priority;

    /**
     * 状态：ENABLE / DISABLE（可单独停用某个工具而不解除关联）
     */
    private EnableEnum status;

    /**
     * 工具来源。
     */
    @Getter
    @AllArgsConstructor
    public enum Type {
        INNER("本地工具"),
        MCP("MCP工具"),
        TOOL("自定义工具"),
        ;

        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        SYNC(1L << 0, "同步, 默认都是同步"),
        ASYNC(1L << 1, "异步");

        private final long mask;
        private final String desc;
    }
}
