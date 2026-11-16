package io.zz.ticket.ticket.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSlaConfig;
import io.zz.ticket.ticket.service.TicketSlaConfigService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * SLA 时限配置管理端接口：按分类 + 优先级配置响应/解决时限与预警阈值。
 */
@RestController
@RequestMapping("/sla-config")
@RequiredArgsConstructor
public class TicketSlaConfigController {
    private final TicketSlaConfigService ticketSlaConfigService;

    @PostMapping("/page")
    public IPage<TicketSlaConfigService.TicketSlaConfigDTO> page(@RequestBody TicketSlaConfigService.PageReq req) {
        return ticketSlaConfigService.page(req);
    }

    @PostMapping("/list")
    public List<TicketSlaConfigService.TicketSlaConfigDTO> list(@RequestBody TicketSlaConfigService.ListReq req) {
        return ticketSlaConfigService.list(req);
    }

    @PostMapping("/detail")
    public TicketSlaConfigService.TicketSlaConfigDTO detail(@RequestBody TicketSlaConfigService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return ticketSlaConfigService.detail(req.getId());
    }

    @PostMapping("/upsert")
    public TicketSlaConfigService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return ticketSlaConfigService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody TicketSlaConfigService.StatReq req) {
        return ticketSlaConfigService.stat(req);
    }

    @Data
    static class UpsertReq {
        Long id;
        Ticket.Category category;
        Ticket.Priority priority;
        Integer responseMinutes;
        Integer resolveMinutes;
        Integer warnPercent;
        Integer escalatePercent;
        EnableEnum status;

        public TicketSlaConfigService.UpsertReq toReq(WebOperator operator) {
            return TicketSlaConfigService.UpsertReq.builder()
                    .config(TicketSlaConfig.builder()
                            .id(id)
                            .category(category)
                            .priority(priority)
                            .responseMinutes(responseMinutes)
                            .resolveMinutes(resolveMinutes)
                            .warnPercent(warnPercent)
                            .escalatePercent(escalatePercent)
                            .status(status)
                            .build())
                    .scene("更新SLA配置")
                    .operator(operator)
                    .build();
        }
    }
}
