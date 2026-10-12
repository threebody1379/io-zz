package io.zz.agent.skill.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.skill.entity.SkillTool;
import io.zz.agent.skill.service.SkillToolService;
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
 * 技能-工具关联。
 */
@RestController
@RequestMapping("/skill-tool")
@RequiredArgsConstructor
public class SkillToolController {
    private final SkillToolService skillToolService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("types", Arrays.stream(SkillTool.Type.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<SkillToolService.SkillToolDTO> page(@RequestBody SkillToolService.PageReq req) {
        return skillToolService.page(req);
    }

    @PostMapping("/list")
    public List<SkillToolService.SkillToolDTO> list(@RequestBody SkillToolService.ListReq req) {
        return skillToolService.list(req);
    }

    @PostMapping("/detail")
    public SkillToolService.SkillToolDTO detail(@RequestBody SkillToolService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return skillToolService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public SkillToolService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return skillToolService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long skillId;
        SkillTool.Type type;
        String toolName;
        Long mcpToolId;
        Long toolId;
        Integer priority;
        EnableEnum status;

        public SkillToolService.UpsertReq toReq(WebOperator operator) {
            return SkillToolService.UpsertReq.builder()
                    .tool(SkillTool.builder()
                            .id(id)
                            .skillId(skillId)
                            .type(type)
                            .toolName(toolName)
                            .mcpToolId(mcpToolId)
                            .toolId(toolId)
                            .priority(priority)
                            .status(status)
                            .build())
                    .scene(id == null ? "新增技能工具" : "更新技能工具")
                    .operator(operator)
                    .build();
        }
    }
}
