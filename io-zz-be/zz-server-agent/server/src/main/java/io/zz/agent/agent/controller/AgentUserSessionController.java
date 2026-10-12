package io.zz.agent.agent.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.agent.entity.AgentUserSession;
import io.zz.agent.agent.service.AgentUserSessionService;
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
 * 用户-智能体会话关联。
 */
@RestController
@RequestMapping("/agent-user-session")
@RequiredArgsConstructor
public class AgentUserSessionController {
    private final AgentUserSessionService agentUserSessionService;

    @PostMapping("/page")
    public IPage<AgentUserSessionService.AgentUserSessionDTO> page(@RequestBody AgentUserSessionService.PageReq req) {
        return agentUserSessionService.page(req);
    }

    @PostMapping("/list")
    public List<AgentUserSessionService.AgentUserSessionDTO> list(@RequestBody AgentUserSessionService.ListReq req) {
        return agentUserSessionService.list(req);
    }

    @PostMapping("/detail")
    public AgentUserSessionService.AgentUserSessionDTO detail(@RequestBody AgentUserSessionService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return agentUserSessionService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public AgentUserSessionService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return agentUserSessionService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long agentId;
        Long userId;
        String threadId;
        /**
         * 会话名称（对话标题）
         */
        String title;

        public AgentUserSessionService.UpsertReq toReq(WebOperator operator) {
            return AgentUserSessionService.UpsertReq.builder()
                    .session(AgentUserSession.builder()
                            .id(id)
                            .agentId(agentId)
                            .userId(userId)
                            .threadId(threadId)
                            .title(title)
                            .build())
                    .scene(id == null ? "新增用户会话" : "更新用户会话")
                    .operator(operator)
                    .build();
        }
    }
}
