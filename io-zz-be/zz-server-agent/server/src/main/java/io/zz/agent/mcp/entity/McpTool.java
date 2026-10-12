package io.zz.agent.mcp.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;

/**
 * MCP 工具（子表）：工具 / 资源 / 提示词，一个服务器下多个。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "mcp_tool", autoResultMap = true)
public class McpTool extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属 MCP 服务器 {@link McpServer#getId()}
     */
    private Long mcpServerId;

    /**
     * 能力类型
     */
    private Type type;

    /**
     * 能力名，对应 MCP 协议里的 name（工具名 / 资源名 / 提示词名）。
     * 注意：不要叫 function，它是 MySQL 保留字，MyBatis-Plus 拼 SQL 时不会加反引号会直接语法报错。
     * name/url
     */
    private String name;

    /**
     * resource类型
     */
    private String url;

    /**
     * 简介：列表页对外展示的一句话描述
     */
    private String title;

    private String description;

    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<Map<String, Object>> arguments;

    /**
     * 入参 JSON Schema
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> inputSchema;

    /**
     * 出参 JSON Schema
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> outputSchema;

    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> meta;

    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> annotations;

    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<String> icons;


    /**
     * 备注（内部使用）
     */
    private String remark;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;

    /**
     * 能力类型。
     */
    @Getter
    @AllArgsConstructor
    public enum Type {
        TOOLS("工具"),
        RESOURCES("资源"),
        PROMPT("提示词"),
        ;

        private final String desc;
    }
}
