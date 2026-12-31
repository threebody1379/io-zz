package io.zz.sns.im.controller;

import io.zz.sns.im.service.WsTicketService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.context.ZzAccount;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/im/ws-ticket")
@RequiredArgsConstructor
public class ImWsTicketController {

    private final WsTicketService ticketService;

    @PostMapping
    public TicketVO issue(@RequestBody TicketReq req, WebOperator operator) {
        ZzAccount account = ZzAccount.builder()
                .accountId(operator.getOperatorId())
                .tenantId(operator.getTenantId())
                .nickName(operator.getOperatorName())
                .tokenType(ZzAccount.TokenType.ACCESS)
                .build();
        return TicketVO.builder().ticket(ticketService.issue(account)).build();
    }

    @Data
    static class TicketReq {
    }

    /** 必须返回对象而非裸 String：项目统一 ResponseWrapperAdvice 会把 String 包成 ApiResp */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    static class TicketVO {
        private String ticket;
    }
}
