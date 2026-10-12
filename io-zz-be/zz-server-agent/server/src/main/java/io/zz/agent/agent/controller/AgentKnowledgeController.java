package io.zz.agent.agent.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.agent.entity.AgentKnowledge;
import io.zz.agent.agent.service.AgentKnowledgeService;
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
 * 智能体-知识库关联。
 */
@RestController
@RequestMapping("/agent-knowledge")
@RequiredArgsConstructor
public class AgentKnowledgeController {
    private final AgentKnowledgeService agentKnowledgeService;

    @PostMapping("/page")
    public IPage<AgentKnowledgeService.AgentKnowledgeDTO> page(@RequestBody AgentKnowledgeService.PageReq req) {
        return agentKnowledgeService.page(req);
    }

    @PostMapping("/list")
    public List<AgentKnowledgeService.AgentKnowledgeDTO> list(@RequestBody AgentKnowledgeService.ListReq req) {
        return agentKnowledgeService.list(req);
    }

    @PostMapping("/detail")
    public AgentKnowledgeService.AgentKnowledgeDTO detail(@RequestBody AgentKnowledgeService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return agentKnowledgeService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public AgentKnowledgeService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return agentKnowledgeService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     * <p>
     * knowledgeCode 为冗余字段，由 Service 按 knowledgeId 回填，无需前端传入。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long agentId;
        Long knowledgeId;

        public AgentKnowledgeService.UpsertReq toReq(WebOperator operator) {
            return AgentKnowledgeService.UpsertReq.builder()
                    .knowledge(AgentKnowledge.builder()
                            .id(id)
                            .agentId(agentId)
                            .knowledgeId(knowledgeId)
                            .build())
                    .scene(id == null ? "新增智能体知识库" : "更新智能体知识库")
                    .operator(operator)
                    .build();
        }
    }
}
