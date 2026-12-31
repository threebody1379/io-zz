package io.zz.ticket.ticket.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.ticket.ticket.entity.TicketCommunication;
import io.zz.ticket.ticket.service.TicketCommunicationService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 工单沟通记录接口：记录工单处理过程中客服与客户的沟通往来（前缀 /ticket/communication）。
 */
@RestController
@RequestMapping("/communication")
@RequiredArgsConstructor
public class TicketCommunicationController {
    private final TicketCommunicationService ticketCommunicationService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "types", Arrays.stream(TicketCommunication.Type.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .toList(),
                "directions", Arrays.stream(TicketCommunication.Direction.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .toList());
    }

    @PostMapping("/page")
    public IPage<TicketCommunicationService.TicketCommunicationDTO> page(
            @RequestBody TicketCommunicationService.PageReq req) {
        return ticketCommunicationService.page(req);
    }

    @PostMapping("/list")
    public List<TicketCommunicationService.TicketCommunicationDTO> list(
            @RequestBody TicketCommunicationService.ListReq req) {
        return ticketCommunicationService.list(req);
    }

    @PostMapping("/detail")
    public TicketCommunicationService.TicketCommunicationDTO detail(
            @RequestBody TicketCommunicationService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return ticketCommunicationService.detail(req.getId());
    }

    @PostMapping("/upsert")
    public TicketCommunicationService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req,
                                                        WebOperator operator) {
        return ticketCommunicationService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        Long ticketId;
        TicketCommunication.Type type;
        TicketCommunication.Direction direction;
        String content;
        String contact;
        LocalDateTime communicateTime;

        public TicketCommunicationService.UpsertReq toReq(WebOperator operator) {
            return TicketCommunicationService.UpsertReq.builder()
                    .communication(TicketCommunication.builder()
                            .id(id)
                            .ticketId(ticketId)
                            .type(type)
                            .direction(direction)
                            .content(content)
                            .contact(contact)
                            .communicateTime(communicateTime)
                            .build())
                    .scene("更新工单沟通记录")
                    .operator(operator)
                    .build();
        }
    }
}
