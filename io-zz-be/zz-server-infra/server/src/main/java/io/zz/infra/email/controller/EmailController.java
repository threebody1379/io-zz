package io.zz.infra.email.controller;

import io.zz.infra.email.api.EmailApi;
import io.zz.infra.email.entity.EmailLog;
import io.zz.infra.email.service.EmailService;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;
import java.util.Set;

@RestController
@RequestMapping("/email")
@RequiredArgsConstructor
public class EmailController implements EmailApi {

    private final EmailService emailService;

    @Override
    @PostMapping("/async-send")
    public void asyncSend(@RequestBody @Validated SendReq sendReq) {
        emailService.enqueue(EmailService.SendReq.builder()
                .email(sendReq)
                .enableFeatures(Set.of(EmailLog.Feature.ASYNC))
                .scene("异步发送")
                .operator(Optional.ofNullable(sendReq.getOperator()).orElse(WebOperator.SYS))
                .build());
    }

    @Override
    @PostMapping("/sync-send")
    public void syncSend(@RequestBody @Validated SendReq sendReq) {
        emailService.enqueue(EmailService.SendReq.builder()
                .email(sendReq)
                .enableFeatures(Set.of(EmailLog.Feature.SYNC))
                .scene("同步发送")
                .operator(Optional.ofNullable(sendReq.getOperator()).orElse(WebOperator.SYS))
                .build());
    }
}
