package io.zz.ticket.ticket.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.flow.api.FlowInstanceApi;
import io.zz.support.common.web.WebOption;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.service.TicketService;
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
        List<WebOption> categories = Arrays.stream(Ticket.Category.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> slaLevels = Arrays.stream(Ticket.SlaLevel.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("features", features, "priorities", priorities, "statuses", statuses,
                "categories", categories, "slaLevels", slaLevels);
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
        return ticketService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody TicketService.StatReq req) {
        return ticketService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String title;
        String content;
        Long typeId;
        Ticket.Category category;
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

        public TicketService.UpsertReq toReq(WebOperator operator) {
            return TicketService.UpsertReq.builder()
                    .ticket(Ticket.builder()
                            .id(id)
                            .code(code)
                            .title(title)
                            .content(content)
                            .typeId(typeId)
                            .category(category)
                            .priority(priority)
                            .status(status)
                            .assigneeId(assigneeId)
                            .assigneeName(assigneeName)
                            .handleWorkGroupId(handleWorkGroupId)
                            .handleWorkGroupName(handleWorkGroupName)
                            .contact(contact)
                            .phone(phone)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新工单")
                    .operator(operator)
                    .build();
        }
    }

    @PostMapping("/submit-approval")
    public TicketService.ApprovalDTO submitApproval(@RequestBody @Validated SubmitApprovalReq req, WebOperator operator) {
        return ticketService.submitApproval(req.toReq(operator));
    }

    @PostMapping("/cancel-approval")
    public TicketService.UpsertDTO cancelApproval(@RequestBody @Validated IdReq req, WebOperator operator) {
        return ticketService.cancelApproval(req.getId(), operator);
    }

    @PostMapping("/flow-progress")
    public FlowInstanceApi.InstanceResult flowProgress(@RequestBody @Validated IdReq req) {
        return ticketService.flowProgress(req.getId());
    }

    @PostMapping("/sync-flow-status")
    public TicketService.UpsertDTO syncFlowStatus(@RequestBody @Validated IdReq req, WebOperator operator) {
        return ticketService.syncFlowStatus(req.getId());
    }

    @PostMapping("/claim")
    public TicketService.UpsertDTO claim(@RequestBody @Validated IdReq req, WebOperator operator) {
        return ticketService.claim(req.getId(), operator);
    }

    @PostMapping("/assign")
    public TicketService.UpsertDTO assign(@RequestBody @Validated AssignReq req, WebOperator operator) {
        return ticketService.assign(req.toReq(operator));
    }

    /** 自动分派：从工作组中按策略选择处理人 */
    @PostMapping("/auto-assign")
    public TicketService.UpsertDTO autoAssign(@RequestBody @Validated AutoAssignReq req, WebOperator operator) {
        return ticketService.autoAssign(req.toReq(operator));
    }

    @Data
    static class IdReq {
        Long id;
    }

    @Data
    static class AssignReq {
        Long id;
        Long assigneeId;
        String assigneeName;
        Long handleWorkGroupId;
        String handleWorkGroupName;

        public TicketService.AssignReq toReq(WebOperator operator) {
            return TicketService.AssignReq.builder()
                    .id(id)
                    .assigneeId(assigneeId)
                    .assigneeName(assigneeName)
                    .handleWorkGroupId(handleWorkGroupId)
                    .handleWorkGroupName(handleWorkGroupName)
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

        public TicketService.AutoAssignReq toReq(WebOperator operator) {
            return TicketService.AutoAssignReq.builder()
                    .id(id)
                    .handleWorkGroupId(handleWorkGroupId)
                    .handleWorkGroupName(handleWorkGroupName)
                    .strategy(strategy)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class SubmitApprovalReq {
        Long id;
        Long templateId;
        Map<String, Object> formData;

        public TicketService.SubmitApprovalReq toReq(WebOperator operator) {
            return TicketService.SubmitApprovalReq.builder()
                    .id(id)
                    .templateId(templateId)
                    .formData(formData)
                    .operator(operator)
                    .build();
        }
    }
}
