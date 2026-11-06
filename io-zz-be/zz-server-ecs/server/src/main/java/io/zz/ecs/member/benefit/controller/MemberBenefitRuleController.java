package io.zz.ecs.member.benefit.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.member.benefit.entity.MemberBenefitRule;
import io.zz.ecs.member.benefit.service.MemberBenefitRuleService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.ConfigFieldUtils;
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

/**
 * 会员权益规则管理端接口。
 * 规则参数全部走 config JSON，新增配置项不需要改表结构。
 */
@RestController
@RequestMapping("/member/benefit/rule")
@RequiredArgsConstructor
public class MemberBenefitRuleController {
    private final MemberBenefitRuleService memberBenefitRuleService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        // types[].ext 带 configClass 与 fields，前端按类型动态渲染配置表单
        List<WebOption> types = Arrays.stream(MemberBenefitRule.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .ext(Map.of(
                                "configClass", e.getConfigClass().getSimpleName(),
                                "fields", ConfigFieldUtils.getConfigFields(e.getConfigClass())))
                        .build())
                .toList();
        List<WebOption> grantTypes = Arrays.stream(MemberBenefitRule.GrantType.values())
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
        return Map.of("types", types, "grantTypes", grantTypes, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<MemberBenefitRuleService.MemberBenefitRuleDTO> page(@RequestBody MemberBenefitRuleService.PageReq req) {
        return memberBenefitRuleService.page(req);
    }

    @PostMapping("/list")
    public List<MemberBenefitRuleService.MemberBenefitRuleDTO> list(@RequestBody MemberBenefitRuleService.ListReq req) {
        return memberBenefitRuleService.list(req);
    }

    @PostMapping("/detail")
    public MemberBenefitRuleService.MemberBenefitRuleDTO detail(@RequestBody MemberBenefitRuleService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return memberBenefitRuleService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public MemberBenefitRuleService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return memberBenefitRuleService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody MemberBenefitRuleService.StatReq req) {
        return memberBenefitRuleService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     * config 按 type 传对应结构的 JSON（字段见 web-options 的 types[].ext.fields）；
     * 规则编码（code）不接收，由后端自动生成；updateNullFields 用于显式清空可空字段。
     */
    @Data
    static class UpsertReq {
        Long id;
        String name;
        MemberBenefitRule.Type type;
        MemberBenefitRule.GrantType grantType;
        String description;
        Map<String, Object> config;
        Integer validDays;
        Integer useLimit;
        EnableEnum status;
        List<String> updateNullFields;

        public MemberBenefitRuleService.UpsertReq toReq(WebOperator operator) {
            return MemberBenefitRuleService.UpsertReq.builder()
                    .rule(MemberBenefitRule.builder()
                            .id(id)
                            .name(name)
                            .type(type)
                            .grantType(grantType)
                            .description(description)
                            .config(config)
                            .validDays(validDays)
                            .useLimit(useLimit)
                            .status(status)
                            .build())
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }
}
