package io.zz.infra.oss.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.oss.entity.OssProviderBucket;
import io.zz.infra.oss.service.OssProviderBucketService;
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
@RequestMapping("/oss/provider/bucket")
@RequiredArgsConstructor
public class OssProviderBucketController {
    private final OssProviderBucketService ossProviderBucketService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> status = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> alcTypes = Arrays.stream(OssProviderBucket.AlcType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(OssProviderBucket.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("status", status, "alcTypes", alcTypes, "features", features);
    }

    @PostMapping("/page")
    public IPage<OssProviderBucketService.OssProviderBucketDTO> page(@RequestBody OssProviderBucketService.PageReq req) {
        return ossProviderBucketService.page(req);
    }

    @PostMapping("/list")
    public List<OssProviderBucketService.OssProviderBucketDTO> list(@RequestBody OssProviderBucketService.ListReq req) {
        return ossProviderBucketService.list(req);
    }

    @PostMapping("/detail")
    public OssProviderBucketService.OssProviderBucketDTO detail(@RequestBody OssProviderBucketService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return ossProviderBucketService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public OssProviderBucketService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return ossProviderBucketService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long providerId;
        String name;
        String alias;
        Set<String> allowSuffix;
        Set<String> forbiddenSuffix;
        Long limitFileSize;
        OssProviderBucket.AlcType alcType;
        EnableEnum status;
        Integer priority;
        // 特性位：OssProviderBucket.Feature.DEFAULT 表示默认桶（调用方未指定别名时选择它）
        Set<OssProviderBucket.Feature> enabledFeatures;
        Set<OssProviderBucket.Feature> disabledFeatures;

        public OssProviderBucketService.UpsertReq toReq(WebOperator operator) {
            return OssProviderBucketService.UpsertReq.builder()
                    .bucket(OssProviderBucket.builder()
                            .id(id)
                            .providerId(providerId)
                            .name(name)
                            .alias(alias)
                            .allowSuffix(allowSuffix)
                            .forbiddenSuffix(forbiddenSuffix)
                            .limitFileSize(limitFileSize)
                            .alcType(alcType)
                            .status(status)
                            .priority(priority)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新对象存储桶")
                    .operator(operator)
                    .build();
        }
    }
}
