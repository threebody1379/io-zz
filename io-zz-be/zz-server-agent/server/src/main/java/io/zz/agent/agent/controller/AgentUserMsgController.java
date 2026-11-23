package io.zz.agent.agent.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.entity.AgentUserMsg;
import io.zz.agent.agent.message.AgentMessage;
import io.zz.agent.agent.service.AgentUserMsgService;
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

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 用户会话消息：按 sessionId / threadId 恢复聊天记录。
 * <p>
 * 存储结构与 {@link AgentMessage} 对齐（{@code role / threadId / agent 元信息 / msgs}），
 * 前端可用同一套渲染逻辑处理实时输出与历史记录。
 */
@RestController
@RequestMapping("/agent-user-msg")
@RequiredArgsConstructor
public class AgentUserMsgController {
    private final AgentUserMsgService agentUserMsgService;

    /**
     * 角色选项（与 {@link AgentMessage#getRole()} 一致）
     */
    private static final List<WebOption> ROLE_OPTIONS = Stream.of("user", "assistant", "tool", "system")
            .map(role -> WebOption.builder().code(role).name(role).build())
            .toList();

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("roles", ROLE_OPTIONS);
    }

    @PostMapping("/page")
    public IPage<AgentUserMsgService.AgentUserMsgDTO> page(@RequestBody AgentUserMsgService.PageReq req) {
        return agentUserMsgService.page(req);
    }

    @PostMapping("/list")
    public List<AgentUserMsgService.AgentUserMsgDTO> list(@RequestBody AgentUserMsgService.ListReq req) {
        return agentUserMsgService.list(req);
    }

    @PostMapping("/detail")
    public AgentUserMsgService.AgentUserMsgDTO detail(@RequestBody AgentUserMsgService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return agentUserMsgService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public AgentUserMsgService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return agentUserMsgService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody AgentUserMsgService.StatReq req) {
        return agentUserMsgService.stat(req);
    }

    /**
     * HTTP 层请求体：字段与 {@link AgentMessage} 对齐，{@code toReq()} 转成 Service 领域模型。
     * <p>
     * sessionId 决定归属（agentId / accountId 由 Service 从会话反查回填）；
     * msgs 里的多模态分片只传引用（mimeType + url / fileId），分片 type 由 Service 按 mimeType 推导。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long sessionId;
        String role;
        String threadId;
        String agentCode;
        AgentDsl.Type agentType;
        String outputKey;
        String finalOutputKey;
        List<AgentMessage.Msg> msgs;

        public AgentUserMsgService.UpsertReq toReq(WebOperator operator) {
            return AgentUserMsgService.UpsertReq.builder()
                    .msg(AgentUserMsg.builder()
                            .id(id)
                            .sessionId(sessionId)
                            .role(role)
                            .threadId(threadId)
                            .agentCode(agentCode)
                            .agentType(agentType)
                            .outputKey(outputKey)
                            .finalOutputKey(finalOutputKey)
                            .msgs(msgs)
                            .build())
                    .scene(id == null ? "新增会话消息" : "更新会话消息")
                    .operator(operator)
                    .build();
        }
    }
}
