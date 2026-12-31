package io.zz.infra.sms.controller;

import io.zz.infra.sms.api.SmsApi;
import io.zz.infra.sms.entity.SmsMsg;
import io.zz.infra.sms.service.SmsService;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.context.ZzContext;
import io.zz.support.common.web.context.ZzAccount;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/sms")
@RequiredArgsConstructor
public class SmsController implements SmsApi {

    private final SmsService smsService;

    @Override
    @PostMapping("/async-send")
    public void asyncSend(@RequestBody SendReq sendReq) {
        fillOperator(sendReq);
        smsService.enqueue(sendReq, Set.of(SmsMsg.Feature.ASYNC), "异步发送");
    }

    @Override
    @PostMapping("/sync-send")
    public void syncSend(@RequestBody SendReq sendReq) {
        fillOperator(sendReq);
        smsService.enqueue(sendReq, Set.of(SmsMsg.Feature.SYNC), "同步发送");
    }

    private void fillOperator(SendReq sendReq) {
        WebOperator operator = ZzContext.getAccountOpt().map(ZzAccount::toOperator).orElse(WebOperator.SYS);
        sendReq.setOperator(operator);
    }

}
