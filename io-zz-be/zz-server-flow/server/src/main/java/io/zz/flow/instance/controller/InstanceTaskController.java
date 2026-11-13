package io.zz.flow.instance.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.service.InstanceTaskService;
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

/**
 * 流程审批任务接口：待办/已办查询与审批办理。
 * <p>
 * 查询一律 POST + JSON body；「我的」通过 mine=true + assigneeId（当前登录用户）表达，
 * 语义为 assignee = 我 或 公共待办（未指定审批人）。办理（/approve）为写操作，
 * 操作人由登录上下文注入，用于权限校验与签收。
 */
@RestController
@RequestMapping("/instance-task")
@RequiredArgsConstructor
public class InstanceTaskController {
    private final InstanceTaskService instanceTaskService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "statuses", Arrays.stream(InstanceTask.Status.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "actions", Arrays.stream(InstanceTask.Action.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<InstanceTaskService.InstanceTaskDTO> page(
            @RequestBody InstanceTaskService.PageReq req) {
        return instanceTaskService.page(req);
    }

    @PostMapping("/list")
    public List<InstanceTaskService.InstanceTaskDTO> list(
            @RequestBody InstanceTaskService.ListReq req) {
        return instanceTaskService.list(req);
    }

    @PostMapping("/detail")
    public InstanceTaskService.InstanceTaskDTO detail(
            @RequestBody InstanceTaskService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return instanceTaskService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody InstanceTaskService.StatReq req) {
        return instanceTaskService.stat(req);
    }

    /**
     * 审批办理：同意（推进流程）/ 驳回（终止流程实例）
     */
    @PostMapping("/approve")
    public InstanceTaskService.ApproveDTO approve(
            @RequestBody @Validated ApproveReq req, WebOperator operator) {
        return instanceTaskService.approve(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class ApproveReq {
        /** 审批任务ID（flow_instance_task.id） */
        Long id;
        /** 办理动作：APPROVED 同意 / REJECTED 驳回 */
        InstanceTask.Action action;
        /** 审批意见（驳回时建议填写） */
        String comment;
        /** 办理人节点修改的表单字段（字段编码 → 值），仅 EDIT / REQUIRED 字段生效 */
        Map<String, Object> formData;

        public InstanceTaskService.ApproveReq toReq(WebOperator operator) {
            return InstanceTaskService.ApproveReq.builder()
                    .id(id)
                    .action(action)
                    .comment(comment)
                    .formData(formData)
                    .operator(operator)
                    .build();
        }
    }
}
