package io.zz.agent.agent.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.entity.AgentSkill;
import io.zz.agent.agent.entity.AgentTool;
import io.zz.agent.agent.entity.AgentKnowledge;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.ConfigFieldUtils;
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
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 智能体配置。
 */
@RestController
@RequestMapping("/agent-dsl")
@RequiredArgsConstructor
public class AgentDslController {
    private final AgentDslService agentService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("types", Arrays.stream(AgentDsl.Type.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc())
                                .ext(Map.of(
                                        "configClass", e.getConfigClass().getSimpleName(),
                                        "composite", e.isComposite(),
                                        "fields", ConfigFieldUtils.getConfigFields(e.getConfigClass())))
                                .build())
                        .collect(Collectors.toList()),
                "saverTypes", Arrays.stream(AgentDsl.SaverType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "features", Arrays.stream(AgentDsl.Feature.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "toolTypes", Arrays.stream(AgentTool.Type.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<AgentDslService.AgentDslDTO> page(@RequestBody AgentDslService.PageReq req) {
        return agentService.page(req);
    }

    @PostMapping("/list")
    public List<AgentDslService.AgentDslDTO> list(@RequestBody AgentDslService.ListReq req) {
        return agentService.list(req);
    }

    @PostMapping("/detail")
    public AgentDslService.AgentDslDTO detail(@RequestBody AgentDslService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedSkills(true);
        req.setNeedTools(true);
        req.setNeedKnowledges(true);
        return agentService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public AgentDslService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return agentService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        AgentDsl.Type type;
        String description;
        String avatar;
        /**
         * 扩展配置，随 type 而异；需要本地大模型的形态（ReAct / LLM 路由 / Supervisor）在此放置
         * systemPrompt / credentialCode / modelCode / temperature / topP，A2A 放 systemPrompt
         */
        Map<String, Object> config;
        AgentDsl.SaverType saverType;
        EnableEnum status;
        Set<AgentDsl.Feature> enabledFeatures;
        Set<AgentDsl.Feature> disabledFeatures;
        /**
         * 技能项：无 id 新增、有 id 更新；更新项不允许携带 agentId
         */
        List<AgentSkill> skills;
        /**
         * 工具项：无 id 新增、有 id 更新；更新项不允许携带 agentId
         */
        List<AgentTool> tools;
        /**
         * 待解除的技能关联 id（agent_skill.id），传入即删除对应子表记录
         */
        Set<Long> disableSkills;
        /**
         * 待解除的工具关联 id（agent_tool.id），传入即删除对应子表记录
         */
        Set<Long> disableTools;
        /**
         * 知识库项：无 id 新增、有 id 更新；更新项不允许携带 agentId
         */
        List<AgentKnowledge> knowledges;
        /**
         * 待解除的知识库关联 id（agent_knowledge.id），传入即删除对应子表记录
         */
        Set<Long> disableKnowledges;

        public AgentDslService.UpsertReq toReq(WebOperator operator) {
            return AgentDslService.UpsertReq.builder()
                    .agent(AgentDsl.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .type(type)
                            .description(description)
                            .avatar(avatar)
                            .config(config)
                            .saverType(saverType)
                            .status(status)
                            .build())
                    .skills(skills)
                    .tools(tools)
                    .disableSkills(disableSkills)
                    .disableTools(disableTools)
                    .knowledges(knowledges)
                    .disableKnowledges(disableKnowledges)
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene(id == null ? "新增智能体" : "更新智能体")
                    .operator(operator)
                    .build();
        }
    }
}
