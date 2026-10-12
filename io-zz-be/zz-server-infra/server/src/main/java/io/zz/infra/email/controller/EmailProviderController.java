package io.zz.infra.email.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.email.entity.EmailProvider;
import io.zz.infra.email.service.EmailProviderService;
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
@RequestMapping("/email/provider")
@RequiredArgsConstructor
public class EmailProviderController {
    private final EmailProviderService emailProviderService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> features = Arrays.stream(EmailProvider.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("features", features);
    }

    @PostMapping("/page")
    public IPage<EmailProviderService.EmailProviderDTO> page(@RequestBody EmailProviderService.PageReq req) {
        return emailProviderService.page(req);
    }

    @PostMapping("/list")
    public List<EmailProviderService.EmailProviderDTO> list(@RequestBody EmailProviderService.ListReq req) {
        return emailProviderService.list(req);
    }

    @PostMapping("/detail")
    public EmailProviderService.EmailProviderDTO detail(@RequestBody EmailProviderService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return emailProviderService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public EmailProviderService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return emailProviderService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String name;
        String code;
        String bean;
        Map<String, Object> config;

        Set<EmailProvider.Feature> enabledFeatures;
        Set<EmailProvider.Feature> disabledFeatures;

        public EmailProviderService.UpsertReq toReq(WebOperator operator) {
            return EmailProviderService.UpsertReq.builder()
                    .provider(EmailProvider.builder()
                            .id(id)
                            .name(name)
                            .code(code)
                            .bean(bean)
                            .config(config)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新邮件供应商")
                    .operator(operator)
                    .build();
        }
    }
}
