package io.zz.agent.agent.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.agent.entity.AgentTool;
import io.zz.agent.agent.service.AgentToolService;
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
 * 智能体-工具关联。
 */
@RestController
@RequestMapping("/agent-tool")
@RequiredArgsConstructor
public class AgentToolController {
    private final AgentToolService agentToolService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("types", Arrays.stream(AgentTool.Type.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<AgentToolService.AgentToolDTO> page(@RequestBody AgentToolService.PageReq req) {
        return agentToolService.page(req);
    }

    @PostMapping("/list")
    public List<AgentToolService.AgentToolDTO> list(@RequestBody AgentToolService.ListReq req) {
        return agentToolService.list(req);
    }

    @PostMapping("/detail")
    public AgentToolService.AgentToolDTO detail(@RequestBody AgentToolService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return agentToolService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public AgentToolService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return agentToolService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long agentId;
        AgentTool.Type type;
        String toolName;
        Long mcpToolId;
        Long toolId;
        Integer priority;
        EnableEnum status;

        public AgentToolService.UpsertReq toReq(WebOperator operator) {
            return AgentToolService.UpsertReq.builder()
                    .tool(AgentTool.builder()
                            .id(id)
                            .agentId(agentId)
                            .type(type)
                            .toolName(toolName)
                            .mcpToolId(mcpToolId)
                            .toolId(toolId)
                            .priority(priority)
                            .status(status)
                            .build())
                    .scene(id == null ? "新增智能体工具" : "更新智能体工具")
                    .operator(operator)
                    .build();
        }
    }
}
