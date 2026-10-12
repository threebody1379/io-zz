package io.zz.agent.agent.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.agent.entity.AgentSkill;
import io.zz.agent.agent.service.AgentSkillService;
import io.zz.agent.skill.entity.Skill;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 智能体-技能关联。
 */
@RestController
@RequestMapping("/agent-skill")
@RequiredArgsConstructor
public class AgentSkillController {
    private final AgentSkillService agentSkillService;

    @PostMapping("/page")
    public IPage<AgentSkillService.AgentSkillDTO> page(@RequestBody AgentSkillService.PageReq req) {
        return agentSkillService.page(req);
    }

    @PostMapping("/list")
    public List<AgentSkillService.AgentSkillDTO> list(@RequestBody AgentSkillService.ListReq req) {
        return agentSkillService.list(req);
    }

    @PostMapping("/detail")
    public AgentSkillService.AgentSkillDTO detail(@RequestBody AgentSkillService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return agentSkillService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public AgentSkillService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return agentSkillService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long agentId;
        Long skillId;
        Integer priority;
        List<Skill.Context> context;

        public AgentSkillService.UpsertReq toReq(WebOperator operator) {
            return AgentSkillService.UpsertReq.builder()
                    .skill(AgentSkill.builder()
                            .id(id)
                            .agentId(agentId)
                            .skillId(skillId)
                            .priority(priority)
                            .context(context)
                            .build())
                    .scene(id == null ? "新增智能体技能" : "更新智能体技能")
                    .operator(operator)
                    .build();
        }
    }
}
