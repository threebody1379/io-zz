package io.zz.agent.tool.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.tool.entity.Tool;
import io.zz.agent.tool.service.ToolService;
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
 * 用户自定义工具（目前仅 HTTP）。
 */
@RestController
@RequestMapping("/tool")
@RequiredArgsConstructor
public class ToolController {
    private final ToolService toolService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("types", Arrays.stream(Tool.Type.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<ToolService.ToolDTO> page(@RequestBody ToolService.PageReq req) {
        return toolService.page(req);
    }

    @PostMapping("/list")
    public List<ToolService.ToolDTO> list(@RequestBody ToolService.ListReq req) {
        return toolService.list(req);
    }

    @PostMapping("/detail")
    public ToolService.ToolDTO detail(@RequestBody ToolService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return toolService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public ToolService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return toolService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody ToolService.StatReq req) {
        return toolService.stat(req);
    }

    /**
     * 测试用：按 id + 入参触发一次 toolCall，返回原始结果。
     */
    @PostMapping("/call")
    public ToolService.CallDTO call(@RequestBody @Validated CallReq req) {
        Zssert.checkNonNull(req.getId(), "工具ID不能为空");
        return toolService.call(req.toReq());
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String name;
        String description;
        Tool.Type type;
        /**
         * 类型相关配置（JSON）。HTTP 类型传 url / method / headers / body。
         */
        Map<String, Object> config;
        Map<String, Object> inputSchema;
        Map<String, Object> outputSchema;
        EnableEnum status;

        public ToolService.UpsertReq toReq(WebOperator operator) {
            return ToolService.UpsertReq.builder()
                    .tool(Tool.builder()
                            .id(id)
                            .name(name)
                            .description(description)
                            .type(type)
                            .config(config)
                            .inputSchema(inputSchema)
                            .outputSchema(outputSchema)
                            .status(status)
                            .build())
                    .scene(id == null ? "新增自定义工具" : "更新自定义工具")
                    .operator(operator)
                    .build();
        }
    }

    /**
     * 测试调用请求体。
     */
    @Data
    static class CallReq {
        Long id;
        Map<String, Object> params;

        public ToolService.CallReq toReq() {
            return ToolService.CallReq.builder()
                    .id(id)
                    .params(params)
                    .build();
        }
    }
}
