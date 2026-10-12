package io.zz.infra.sms.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.sms.entity.SmsTemplate;
import io.zz.infra.sms.service.SmsTemplateService;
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

@RestController
@RequestMapping("/sms/template")
@RequiredArgsConstructor
public class SmsTemplateController {
    private final SmsTemplateService smsTemplateService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> types = Arrays.stream(SmsTemplate.SmsType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.name())
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(SmsTemplate.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.name())
                        .build())
                .toList();
        return Map.of("types", types, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<SmsTemplateService.SmsTemplateDTO> page(@RequestBody SmsTemplateService.PageReq req) {
        return smsTemplateService.page(req);
    }

    @PostMapping("/list")
    public List<SmsTemplateService.SmsTemplateDTO> list(@RequestBody SmsTemplateService.ListReq req) {
        return smsTemplateService.list(req);
    }

    @PostMapping("/detail")
    public SmsTemplateService.SmsTemplateDTO detail(@RequestBody SmsTemplateService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return smsTemplateService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public SmsTemplateService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return smsTemplateService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String name;
        String code;
        SmsTemplate.SmsType type;
        String content;
        SmsTemplate.Status status;
        List<SmsTemplate.ProviderMeta> providers;
        Integer maxRetryCount;

        public SmsTemplateService.UpsertReq toReq(WebOperator operator) {
            return SmsTemplateService.UpsertReq.builder()
                    .template(SmsTemplate.builder()
                            .id(id)
                            .name(name)
                            .code(code)
                            .type(type)
                            .content(content)
                            .status(status)
                            .providers(providers)
                            .maxRetryCount(maxRetryCount)
                            .build())
                    .scene("更新短信模板")
                    .operator(operator)
                    .build();
        }
    }
}
