package io.zz.ticket.ticket.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketType;
import io.zz.ticket.ticket.service.TicketTypeService;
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
 * 工单类型管理端接口：维护分类、默认处理组、默认分配策略与审批流程模板绑定。
 */
@RestController
@RequestMapping("/type")
@RequiredArgsConstructor
public class TicketTypeController {
    private final TicketTypeService ticketTypeService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "categories", Arrays.stream(Ticket.Category.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .toList(),
                "priorities", Arrays.stream(Ticket.Priority.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .toList(),
                "dispatchStrategies", TicketType.dispatchStrategyOptions(),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .toList());
    }

    @PostMapping("/page")
    public IPage<TicketTypeService.TicketTypeDTO> page(@RequestBody TicketTypeService.PageReq req) {
        return ticketTypeService.page(req);
    }

    @PostMapping("/list")
    public List<TicketTypeService.TicketTypeDTO> list(@RequestBody TicketTypeService.ListReq req) {
        return ticketTypeService.list(req);
    }

    @PostMapping("/detail")
    public TicketTypeService.TicketTypeDTO detail(@RequestBody TicketTypeService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return ticketTypeService.detail(req.getId());
    }

    @PostMapping("/upsert")
    public TicketTypeService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return ticketTypeService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody TicketTypeService.StatReq req) {
        return ticketTypeService.stat(req);
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String description;
        Ticket.Category category;
        String flowTemplateCode;
        Ticket.Priority defaultPriority;
        Long defaultWorkGroupId;
        String defaultWorkGroupName;
        String defaultDispatchStrategy;
        Integer sort;
        EnableEnum status;

        public TicketTypeService.UpsertReq toReq(WebOperator operator) {
            return TicketTypeService.UpsertReq.builder()
                    .type(TicketType.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .description(description)
                            .category(category)
                            .flowTemplateCode(flowTemplateCode)
                            .defaultPriority(defaultPriority)
                            .defaultWorkGroupId(defaultWorkGroupId)
                            .defaultWorkGroupName(defaultWorkGroupName)
                            .defaultDispatchStrategy(defaultDispatchStrategy)
                            .sort(sort)
                            .status(status)
                            .build())
                    .scene("更新工单类型")
                    .operator(operator)
                    .build();
        }
    }
}
