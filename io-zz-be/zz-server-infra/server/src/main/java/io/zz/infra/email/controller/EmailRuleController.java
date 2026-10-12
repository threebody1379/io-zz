package io.zz.infra.email.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.email.entity.EmailRule;
import io.zz.infra.email.service.EmailRuleService;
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
@RequestMapping("/email/rule")
@RequiredArgsConstructor
public class EmailRuleController {
    private final EmailRuleService emailRuleService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> features = Arrays.stream(EmailRule.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("features", features);
    }

    @PostMapping("/page")
    public IPage<EmailRuleService.EmailRuleDTO> page(@RequestBody EmailRuleService.PageReq req) {
        return emailRuleService.page(req);
    }

    @PostMapping("/list")
    public List<EmailRuleService.EmailRuleDTO> list(@RequestBody EmailRuleService.ListReq req) {
        return emailRuleService.list(req);
    }

    @PostMapping("/detail")
    public EmailRuleService.EmailRuleDTO detail(@RequestBody EmailRuleService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return emailRuleService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public EmailRuleService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return emailRuleService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String name;
        String code;
        String defaultSubject;
        String providerCode;
        String defaultRecipients;
        String contentBuilder;
        String templateContent;
        Integer priority;

        Set<EmailRule.Feature> enabledFeatures;
        Set<EmailRule.Feature> disabledFeatures;

        public EmailRuleService.UpsertReq toReq(WebOperator operator) {
            return EmailRuleService.UpsertReq.builder()
                    .rule(EmailRule.builder()
                            .id(id)
                            .name(name)
                            .code(code)
                            .defaultSubject(defaultSubject)
                            .providerCode(providerCode)
                            .defaultRecipients(defaultRecipients)
                            .contentBuilder(contentBuilder)
                            .templateContent(templateContent)
                            .priority(priority)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新邮件规则")
                    .operator(operator)
                    .build();
        }
    }
}
