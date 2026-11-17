package io.zz.ticket.ticket.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.flow.api.FlowInstanceApi;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSla;
import io.zz.ticket.ticket.processor.TicketProcessor;
import io.zz.ticket.ticket.service.TicketService;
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
import java.util.Set;

/**
 * 工单接口：查询直连 Service，写操作统一转 {@link TicketService.ProcessReq} 按 Action 分发，
 * 再从 ProcessResult 取回该端点的返回模型。HTTP 请求体与返回结构保持不变。
 */
@RestController
@RequestMapping("/ticket")
@RequiredArgsConstructor
public class TicketController {
    private final TicketService ticketService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> features = Arrays.stream(Ticket.Feature.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> priorities = Arrays.stream(Ticket.Priority.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> statuses = Arrays.stream(Ticket.Status.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> slaLevels = Arrays.stream(TicketSla.Level.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("features", features, "priorities", priorities, "statuses", statuses,
                "slaLevels", slaLevels);
    }

    @PostMapping("/page")
    public IPage<TicketService.TicketDTO> page(@RequestBody TicketService.PageReq req) {
        return ticketService.page(req);
    }

    @PostMapping("/list")
    public List<TicketService.TicketDTO> list(@RequestBody TicketService.ListReq req) {
        return ticketService.list(req);
    }

    @PostMapping("/detail")
    public TicketService.TicketDTO detail(@RequestBody TicketService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return ticketService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public TicketService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return ticketService.process(req.toProcessReq(operator)).data(TicketService.UpsertDTO.class);
    }

    @PostMapping("/submit-approval")
    public TicketService.ApprovalDTO submitApproval(@RequestBody @Validated SubmitApprovalReq req,
                                                    WebOperator operator) {
        return ticketService.process(req.toProcessReq(operator)).data(TicketService.ApprovalDTO.class);
    }

    @PostMapping("/cancel-approval")
    public TicketService.UpsertDTO cancelApproval(@RequestBody @Validated IdReq req, WebOperator operator) {
        return ticketService.process(req.toProcessReq(TicketProcessor.Action.CANCEL_APPROVAL, operator))
                .data(TicketService.UpsertDTO.class);
    }

    @PostMapping("/flow-progress")
    public FlowInstanceApi.InstanceResult flowProgress(@RequestBody @Validated IdReq req) {
        return ticketService.flowProgress(req.getId());
    }

    @PostMapping("/sync-flow-status")
    public TicketService.UpsertDTO syncFlowStatus(@RequestBody @Validated IdReq req, WebOperator operator) {
        return ticketService.process(req.toProcessReq(TicketProcessor.Action.SYNC_FLOW_STATUS, operator))
                .data(TicketService.UpsertDTO.class);
    }

    @PostMapping("/claim")
    public TicketService.UpsertDTO claim(@RequestBody @Validated IdReq req, WebOperator operator) {
        return ticketService.process(req.toProcessReq(TicketProcessor.Action.CLAIM, operator))
                .data(TicketService.UpsertDTO.class);
    }

    @PostMapping("/assign")
    public TicketService.UpsertDTO assign(@RequestBody @Validated AssignReq req, WebOperator operator) {
        return ticketService.process(req.toProcessReq(operator)).data(TicketService.UpsertDTO.class);
    }

    /** 自动分派：从工作组中按策略选择处理人 */
    @PostMapping("/auto-assign")
    public TicketService.UpsertDTO autoAssign(@RequestBody @Validated AutoAssignReq req, WebOperator operator) {
        return ticketService.process(req.toProcessReq(operator)).data(TicketService.UpsertDTO.class);
    }

    @Data
    static class IdReq {
        Long id;

        public TicketService.ProcessReq toProcessReq(TicketProcessor.Action action, WebOperator operator) {
            return TicketService.ProcessReq.builder()
                    .action(action)
                    .id(id)
                    .operator(operator)
                    .build();
        }
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toProcessReq() 转成动作请求，业务参数由 processor 自行解析。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String title;
        String content;
        String bizType;
        String bizNo;
        Long typeId;
        Long categoryId;
        Ticket.Priority priority;
        Ticket.Status status;
        Long assigneeId;
        String assigneeName;
        Long handleWorkGroupId;
        String handleWorkGroupName;
        String contact;
        String phone;
        Set<Ticket.Feature> enabledFeatures;
        Set<Ticket.Feature> disabledFeatures;

        public TicketService.ProcessReq toProcessReq(WebOperator operator) {
            Map<String, Object> params = new HashMap<>();
            params.put("ticket", Ticket.builder()
                    .id(id)
                    .code(code)
                    .title(title)
                    .content(content)
                    .bizType(bizType)
                    .bizNo(bizNo)
                    .typeId(typeId)
                    .categoryId(categoryId)
                    .priority(priority)
                    .status(status)
                    .assigneeId(assigneeId)
                    .assigneeName(assigneeName)
                    .handleWorkGroupId(handleWorkGroupId)
                    .handleWorkGroupName(handleWorkGroupName)
                    .contact(contact)
                    .phone(phone)
                    .build());
            params.put("enableFeatures", enabledFeatures);
            params.put("disableFeatures", disabledFeatures);
            params.put("scene", "更新工单");
            return TicketService.ProcessReq.builder()
                    .action(TicketProcessor.Action.UPSERT)
                    .params(params)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class AssignReq {
        Long id;
        Long assigneeId;
        String assigneeName;
        Long handleWorkGroupId;
        String handleWorkGroupName;

        public TicketService.ProcessReq toProcessReq(WebOperator operator) {
            Map<String, Object> params = new HashMap<>();
            params.put("assigneeId", assigneeId);
            params.put("assigneeName", assigneeName);
            params.put("handleWorkGroupId", handleWorkGroupId);
            params.put("handleWorkGroupName", handleWorkGroupName);
            return TicketService.ProcessReq.builder()
                    .action(TicketProcessor.Action.ASSIGN)
                    .id(id)
                    .params(params)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class AutoAssignReq {
        Long id;
        Long handleWorkGroupId;
        String handleWorkGroupName;
        TicketService.AutoAssignStrategy strategy;

        public TicketService.ProcessReq toProcessReq(WebOperator operator) {
            Map<String, Object> params = new HashMap<>();
            params.put("handleWorkGroupId", handleWorkGroupId);
            params.put("handleWorkGroupName", handleWorkGroupName);
            params.put("strategy", strategy);
            return TicketService.ProcessReq.builder()
                    .action(TicketProcessor.Action.AUTO_ASSIGN)
                    .id(id)
                    .params(params)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class SubmitApprovalReq {
        Long id;
        Long templateId;
        Map<String, Object> formData;

        public TicketService.ProcessReq toProcessReq(WebOperator operator) {
            Map<String, Object> params = new HashMap<>();
            params.put("templateId", templateId);
            params.put("formData", formData);
            return TicketService.ProcessReq.builder()
                    .action(TicketProcessor.Action.SUBMIT_APPROVAL)
                    .id(id)
                    .params(params)
                    .operator(operator)
                    .build();
        }
    }
}
