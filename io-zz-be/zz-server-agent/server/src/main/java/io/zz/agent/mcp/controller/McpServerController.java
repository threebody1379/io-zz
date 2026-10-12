package io.zz.agent.mcp.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.mcp.entity.McpServer;
import io.zz.agent.mcp.entity.McpTool;
import io.zz.agent.mcp.event.inner.handler.InitMcpToolsHandler;
import io.zz.agent.mcp.service.McpServerService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;


/**
 * MCP 服务器。
 */
@RestController
@RequestMapping("/mcp-server")
@RequiredArgsConstructor
public class McpServerController {
    private final McpServerService mcpServerService;
    private final InitMcpToolsHandler initMcpToolsHandler;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("types", Arrays.stream(McpServer.Type.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "healthStatuses", Arrays.stream(McpServer.HealthStatus.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<McpServerService.McpServerDTO> page(@RequestBody McpServerService.PageReq req) {
        return mcpServerService.page(req);
    }

    @PostMapping("/list")
    public List<McpServerService.McpServerDTO> list(@RequestBody McpServerService.ListReq req) {
        return mcpServerService.list(req);
    }

    @PostMapping("/detail")
    public McpServerService.McpServerDTO detail(@RequestBody McpServerService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedTools(true);
        return mcpServerService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public McpServerService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return mcpServerService.upsert(req.toReq(operator));
    }

    @PostMapping("/tool/refresh")
    public void refresh(@RequestBody @Validated McpServerService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        McpServerService.McpServerDTO mcpServer = mcpServerService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        initMcpToolsHandler.initTools(mcpServer);

    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String name;
        McpServer.Type type;
        String url;
        String command;
        String args;
        String shortDesc;
        McpServer.HealthStatus healthStatus;
        String remark;
        EnableEnum status;
        /**
         * 工具项：无 id 新增、有 id 更新；更新项不允许携带 mcpServerId
         */
        List<McpTool> tools;

        public McpServerService.UpsertReq toReq(WebOperator operator) {
            return McpServerService.UpsertReq.builder()
                    .server(McpServer.builder()
                            .id(id)
                            .name(name)
                            .type(type)
                            .url(url)
                            .command(command)
                            .args(args)
                            .shortDesc(shortDesc)
                            .healthStatus(healthStatus)
                            .remark(remark)
                            .status(status)
                            .build())
                    .tools(tools)
                    .scene(id == null ? "新增MCP服务器" : "更新MCP服务器")
                    .operator(operator)
                    .build();
        }
    }
}
