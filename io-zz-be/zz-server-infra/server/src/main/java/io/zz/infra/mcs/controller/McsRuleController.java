package io.zz.infra.mcs.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.mcs.entity.McsRule;
import io.zz.infra.mcs.service.McsRuleService;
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
@RequestMapping("/mcs-rule")
@RequiredArgsConstructor
public class McsRuleController {
    private final McsRuleService mcsRuleService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> pushTypes = Arrays.stream(McsRule.PushType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(McsRule.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("pushTypes", pushTypes, "statuses", statuses, "features", features);
    }

    @PostMapping("/page")
    public IPage<McsRuleService.McsRuleDTO> page(@RequestBody McsRuleService.PageReq req) {
        return mcsRuleService.page(req);
    }

    @PostMapping("/list")
    public List<McsRuleService.McsRuleDTO> list(@RequestBody McsRuleService.ListReq req) {
        return mcsRuleService.list(req);
    }

    @PostMapping("/detail")
    public McsRuleService.McsRuleDTO detail(@RequestBody McsRuleService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return mcsRuleService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public McsRuleService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return mcsRuleService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String title;
        String templateContent;
        List<McsRule.RuleItem> items;
        EnableEnum status;
        Set<McsRule.Feature> enabledFeatures;
        Set<McsRule.Feature> disabledFeatures;

        public McsRuleService.UpsertReq toReq(WebOperator operator) {
            return McsRuleService.UpsertReq.builder()
                    .rule(McsRule.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .title(title)
                            .templateContent(templateContent)
                            .items(items)
                            .status(status)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新消息规则")
                    .operator(operator)
                    .build();
        }
    }
}
