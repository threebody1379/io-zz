package io.zz.agent.mcp.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.mcp.entity.McpTool;
import io.zz.agent.mcp.service.McpToolService;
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
 * MCP 工具（工具 / 资源 / 提示词）。
 */
@RestController
@RequestMapping("/mcp-tool")
@RequiredArgsConstructor
public class McpToolController {
    private final McpToolService mcpToolService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("types", Arrays.stream(McpTool.Type.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<McpToolService.McpToolDTO> page(@RequestBody McpToolService.PageReq req) {
        return mcpToolService.page(req);
    }

    @PostMapping("/list")
    public List<McpToolService.McpToolDTO> list(@RequestBody McpToolService.ListReq req) {
        return mcpToolService.list(req);
    }

    @PostMapping("/detail")
    public McpToolService.McpToolDTO detail(@RequestBody McpToolService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return mcpToolService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public McpToolService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return mcpToolService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long mcpServerId;
        McpTool.Type type;
        String name;
        /**
         * resource 类型的资源地址
         */
        String url;
        String title;
        String description;
        /**
         * prompt 类型的入参列表
         */
        List<Map<String, Object>> arguments;
        /**
         * 入参 JSON Schema，直接传 JSON 对象
         */
        Map<String, Object> inputSchema;
        /**
         * 出参 JSON Schema，直接传 JSON 对象
         */
        Map<String, Object> outputSchema;
        /**
         * 元数据，直接传 JSON 对象
         */
        Map<String, Object> meta;
        /**
         * 工具注解（只读/破坏性等提示），直接传 JSON 对象
         */
        Map<String, Object> annotations;
        List<String> icons;
        String remark;
        EnableEnum status;

        public McpToolService.UpsertReq toReq(WebOperator operator) {
            return McpToolService.UpsertReq.builder()
                    .tool(McpTool.builder()
                            .id(id)
                            .mcpServerId(mcpServerId)
                            .type(type)
                            .name(name)
                            .url(url)
                            .title(title)
                            .description(description)
                            .arguments(arguments)
                            .inputSchema(inputSchema)
                            .outputSchema(outputSchema)
                            .meta(meta)
                            .annotations(annotations)
                            .icons(icons)
                            .remark(remark)
                            .status(status)
                            .build())
                    .scene(id == null ? "新增MCP工具" : "更新MCP工具")
                    .operator(operator)
                    .build();
        }
    }
}
