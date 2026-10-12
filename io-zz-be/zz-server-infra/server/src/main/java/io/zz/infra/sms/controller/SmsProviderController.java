package io.zz.infra.sms.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.sms.entity.SmsProvider;
import io.zz.infra.sms.service.SmsProviderService;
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
@RequestMapping("/sms/provider")
@RequiredArgsConstructor
public class SmsProviderController {
    private final SmsProviderService smsProviderService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> types = Arrays.stream(SmsProvider.SmsProviderType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(SmsProvider.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("types", types, "features", features);
    }

    @PostMapping("/page")
    public IPage<SmsProviderService.SmsProviderDTO> page(@RequestBody SmsProviderService.PageReq req) {
        return smsProviderService.page(req);
    }

    @PostMapping("/list")
    public List<SmsProviderService.SmsProviderDTO> list(@RequestBody SmsProviderService.ListReq req) {
        return smsProviderService.list(req);
    }

    @PostMapping("/detail")
    public SmsProviderService.SmsProviderDTO detail(@RequestBody SmsProviderService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return smsProviderService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public SmsProviderService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return smsProviderService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String name;
        String code;
        // 短信供应商类型（如 MOCK），决定 Provider 实现类与 config 结构
        SmsProvider.SmsProviderType type;
        Map<String, Object> config;

        Set<SmsProvider.Feature> enabledFeatures;
        Set<SmsProvider.Feature> disabledFeatures;

        public SmsProviderService.UpsertReq toReq(WebOperator operator) {
            return SmsProviderService.UpsertReq.builder()
                    .provider(SmsProvider.builder()
                            .id(id)
                            .name(name)
                            .code(code)
                            .type(type)
                            .config(config)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新短信供应商")
                    .operator(operator)
                    .build();
        }
    }
}
