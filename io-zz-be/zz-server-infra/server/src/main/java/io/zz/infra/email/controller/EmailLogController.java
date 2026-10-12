package io.zz.infra.email.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.email.entity.EmailLog;
import io.zz.infra.email.service.EmailLogService;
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
import java.util.Set;

@RestController
@RequestMapping("/email/log")
@RequiredArgsConstructor
public class EmailLogController {
    private final EmailLogService emailLogService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EmailLog.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(EmailLog.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses, "features", features);
    }

    @PostMapping("/page")
    public IPage<EmailLogService.EmailLogDTO> page(@RequestBody EmailLogService.PageReq req) {
        return emailLogService.page(req);
    }

    @PostMapping("/list")
    public List<EmailLogService.EmailLogDTO> list(@RequestBody EmailLogService.ListReq req) {
        return emailLogService.list(req);
    }

    @PostMapping("/detail")
    public EmailLogService.EmailLogDTO detail(@RequestBody EmailLogService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return emailLogService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public EmailLogService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return emailLogService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        Long ruleId;
        String ruleCode;
        EmailLog.Status status;
        String subject;
        String recipients;
        String ccMails;
        String content;
        Map<String, Object> params;
        List<EmailLog.Attachment> attachments;
        String bizType;
        String bizNo;

        Set<EmailLog.Feature> enabledFeatures;
        Set<EmailLog.Feature> disabledFeatures;

        public EmailLogService.UpsertReq toReq(WebOperator operator) {
            return EmailLogService.UpsertReq.builder()
                    .log(EmailLog.builder()
                            .id(id)
                            .ruleId(ruleId)
                            .ruleCode(ruleCode)
                            .status(status)
                            .subject(subject)
                            .recipients(recipients)
                            .ccMails(ccMails)
                            .content(content)
                            .params(params)
                            .attachments(attachments)
                            .bizType(bizType)
                            .bizNo(bizNo)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新邮件日志")
                    .operator(operator)
                    .build();
        }
    }
}
