package io.zz.agent.mcp.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * MCP 服务器：一个服务器对外暴露 N 个工具（{@link McpTool}）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "mcp_server", autoResultMap = true)
public class McpServer extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 服务器编码，租户内唯一
     */
    private String code;

    /**
     * 服务器名称
     */
    private String name;

    /**
     * 传输方式
     */
    private Type type;

    /**
     * 服务地址，如 https://mcp.example.com；STDIO 类型为空
     */
    private String url;

    /**
     * STDIO 类型的启动命令，如 npx、uvx
     */
    private String command;

    /**
     * STDIO 类型的启动参数（JSON 数组）
     */
    private String args;

    /**
     * 简介：列表页对外展示的一句话描述
     */
    private String shortDesc;

    private Integer toolsCount;

    /**
     * 健康状态，由健康检查任务更新
     */
    private HealthStatus healthStatus;

    /**
     * 最近一次健康检查时间
     */
    private LocalDateTime heartbeatTime;

    /**
     * 备注（内部使用）
     */
    private String remark;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;

    /**
     * 传输方式，对齐 MCP 官方：SSE / Streamable HTTP / STDIO。
     */
    @Getter
    @AllArgsConstructor
    public enum Type {
        SSE("SSE"),
        STREAMABLE_HTTP("Streamable HTTP"),
        STDIO("本地进程(STDIO)"),
        ;

        private final String desc;
    }

    /**
     * 健康状态。
     */
    @Getter
    @AllArgsConstructor
    public enum HealthStatus {
        UNKNOWN("未检测"),
        ONLINE("在线"),
        OFFLINE("离线"),
        ;

        private final String desc;
    }
}
