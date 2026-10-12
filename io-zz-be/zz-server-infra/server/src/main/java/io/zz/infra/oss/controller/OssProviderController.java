package io.zz.infra.oss.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.oss.api.OssApi;
import io.zz.infra.oss.entity.OssProvider;
import io.zz.infra.oss.service.OssProviderService;
import io.zz.support.common.enums.EnableEnum;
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
@RequestMapping("/oss/provider")
@RequiredArgsConstructor
public class OssProviderController {
    private final OssProviderService ossProviderService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> status = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> types = Arrays.stream(OssApi.OssProviderType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(OssProvider.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("status", status, "types", types, "features", features);
    }

    @PostMapping("/page")
    public IPage<OssProviderService.OssProviderDTO> page(@RequestBody OssProviderService.PageReq req) {
        return ossProviderService.page(req);
    }

    @PostMapping("/list")
    public List<OssProviderService.OssProviderDTO> list(@RequestBody OssProviderService.ListReq req) {
        return ossProviderService.list(req);
    }

    @PostMapping("/detail")
    public OssProviderService.OssProviderDTO detail(@RequestBody OssProviderService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return ossProviderService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public OssProviderService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return ossProviderService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        OssApi.OssProviderType type;
        String endpoint;
        // 按 type 对应的配置结构传入（如 ALI_OSS / MIN_IO 走 OssConfig：accessKey / accessSecret / region）
        Map<String, Object> config;
        Integer priority;
        EnableEnum status;
        // 特性位：OssProvider.Feature.DEFAULT 表示默认服务商（调用方未指定类型时选择它）
        Set<OssProvider.Feature> enabledFeatures;
        Set<OssProvider.Feature> disabledFeatures;

        public OssProviderService.UpsertReq toReq(WebOperator operator) {
            return OssProviderService.UpsertReq.builder()
                    .provider(OssProvider.builder()
                            .id(id)
                            .type(type)
                            .endpoint(endpoint)
                            .config(config)
                            .priority(priority)
                            .status(status)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新对象存储服务商")
                    .operator(operator)
                    .build();
        }
    }
}
