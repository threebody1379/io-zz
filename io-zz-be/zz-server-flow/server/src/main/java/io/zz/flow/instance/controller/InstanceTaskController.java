package io.zz.flow.instance.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.processor.task.InstanceTaskProcessor;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 流程审批任务接口：待办/已办查询与审批办理。
 * <p>
 * 既有 HTTP 端点与请求/返回结构保持不变，这里只做适配：把请求体转成
 * {@link InstanceTaskService.ProcessReq} 交给 {@code InstanceTaskService#process} 按 Action 分发，
 * 再从统一的 ProcessResult 中取回该端点的返回模型。新增动作只需加一个端点 + Action 枚举项 + processor。
 * 查询一律 POST + JSON body；「我的」通过 mine=true + assigneePersonId（当前登录用户）表达，
 * 语义为 assignee = 我 或 公共待办（未指定审批人）。写操作的操作人由登录上下文注入。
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
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "signTypes", Arrays.stream(InstanceTask.SignType.values())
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
        return instanceTaskService.process(req.toProcessReq(operator))
                .data(InstanceTaskService.ApproveDTO.class);
    }

    /**
     * 转交待办：把本人未办理的待办转交给指定人员（转出人不再看到该待办）
     */
    @PostMapping("/transfer")
    public InstanceTaskService.TransferDTO transfer(
            @RequestBody @Validated TransferReq req, WebOperator operator) {
        return instanceTaskService.process(req.toProcessReq(operator))
                .data(InstanceTaskService.TransferDTO.class);
    }

    /**
     * 委托（代办）：把本人未办理的待办委托给指定人员代为办理（委托人仍可追溯）
     */
    @PostMapping("/delegate")
    public InstanceTaskService.DelegateDTO delegate(
            @RequestBody @Validated DelegateReq req, WebOperator operator) {
        return instanceTaskService.process(req.toProcessReq(operator))
                .data(InstanceTaskService.DelegateDTO.class);
    }

    /**
     * 解除委托：代办人退回 / 委托人收回，待办回到委托人
     */
    @PostMapping("/undelegate")
    public InstanceTaskService.DelegateDTO undelegate(
            @RequestBody @Validated UndelegateReq req, WebOperator operator) {
        return instanceTaskService.process(req.toProcessReq(operator))
                .data(InstanceTaskService.DelegateDTO.class);
    }

    /**
     * 加签：在当前节点追加加签人（前加签 / 后加签 / 并行加签），全员同意后节点才办结
     */
    @PostMapping("/add-sign")
    public InstanceTaskService.AddSignDTO addSign(
            @RequestBody @Validated AddSignReq req, WebOperator operator) {
        return instanceTaskService.process(req.toProcessReq(operator))
                .data(InstanceTaskService.AddSignDTO.class);
    }

    /**
     * 撤回加签：撤回本节点尚未办理的加签待办（加签发起人或加签人本人可撤回）
     */
    @PostMapping("/cancel-sign")
    public InstanceTaskService.CancelSignDTO cancelSign(
            @RequestBody @Validated CancelSignReq req, WebOperator operator) {
        return instanceTaskService.process(req.toProcessReq(operator))
                .data(InstanceTaskService.CancelSignDTO.class);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toProcessReq() 转成动作请求。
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

        public InstanceTaskService.ProcessReq toProcessReq(WebOperator operator) {
            Map<String, Object> params = new HashMap<>();
            params.put("action", action == null ? null : action.name());
            params.put("comment", comment);
            params.put("formData", formData);
            return processReq(InstanceTaskProcessor.Action.APPROVE, id, params, operator);
        }
    }

    /**
     * 转交请求体
     */
    @Data
    static class TransferReq {
        /** 审批任务ID（flow_instance_task.id） */
        Long id;
        /** 目标受理人ID */
        Long targetPersonId;
        /** 转交原因 */
        String comment;

        public InstanceTaskService.ProcessReq toProcessReq(WebOperator operator) {
            Map<String, Object> params = new HashMap<>();
            params.put("targetPersonId", targetPersonId);
            params.put("comment", comment);
            return processReq(InstanceTaskProcessor.Action.TRANSFER, id, params, operator);
        }
    }

    /**
     * 委托（代办）请求体
     */
    @Data
    static class DelegateReq {
        /** 审批任务ID（flow_instance_task.id） */
        Long id;
        /** 代办人ID */
        Long targetPersonId;
        /** 委托说明 */
        String comment;

        public InstanceTaskService.ProcessReq toProcessReq(WebOperator operator) {
            Map<String, Object> params = new HashMap<>();
            params.put("targetPersonId", targetPersonId);
            params.put("comment", comment);
            return processReq(InstanceTaskProcessor.Action.DELEGATE, id, params, operator);
        }
    }

    /**
     * 解除委托请求体（代办人退回 / 委托人收回）
     */
    @Data
    static class UndelegateReq {
        /** 审批任务ID（flow_instance_task.id） */
        Long id;
        /** 解除原因 */
        String comment;

        public InstanceTaskService.ProcessReq toProcessReq(WebOperator operator) {
            Map<String, Object> params = new HashMap<>();
            params.put("comment", comment);
            return processReq(InstanceTaskProcessor.Action.UNDELEGATE, id, params, operator);
        }
    }

    /**
     * 加签请求体：可一次加多个人，按 type 决定与原审批人的先后顺序
     */
    @Data
    static class AddSignReq {
        /** 审批任务ID（flow_instance_task.id） */
        Long id;
        /** 加签人ID集合 */
        List<Long> personIds;
        /** 加签类型：BEFORE 前加签 / AFTER 后加签 / PARALLEL 并行加签（不传按并行） */
        InstanceTask.SignType type;
        /** 加签说明 */
        String comment;

        public InstanceTaskService.ProcessReq toProcessReq(WebOperator operator) {
            Map<String, Object> params = new HashMap<>();
            params.put("personIds", personIds);
            params.put("type", type == null ? null : type.name());
            params.put("comment", comment);
            return processReq(InstanceTaskProcessor.Action.ADD_SIGN, id, params, operator);
        }
    }

    /**
     * 撤回加签请求体
     */
    @Data
    static class CancelSignReq {
        /** 审批任务ID（该节点任意记录ID：原待办或加签待办） */
        Long id;
        /** 只撤回指定加签人（为空撤回全部可撤回的加签） */
        List<Long> personIds;
        /** 撤回原因 */
        String comment;

        public InstanceTaskService.ProcessReq toProcessReq(WebOperator operator) {
            Map<String, Object> params = new HashMap<>();
            params.put("personIds", personIds);
            params.put("comment", comment);
            return processReq(InstanceTaskProcessor.Action.CANCEL_SIGN, id, params, operator);
        }
    }

    /** 组装动作请求：id 定位待办，其余业务字段放 params 由处理器自行解析。 */
    private static InstanceTaskService.ProcessReq processReq(InstanceTaskProcessor.Action action,
                                                             Long id, Map<String, Object> params,
                                                             WebOperator operator) {
        return InstanceTaskService.ProcessReq.builder()
                .action(action)
                .id(id)
                .params(params)
                .operator(operator)
                .build();
    }
}
