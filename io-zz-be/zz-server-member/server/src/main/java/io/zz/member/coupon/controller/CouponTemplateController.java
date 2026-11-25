package io.zz.member.coupon.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.member.coupon.entity.CouponTemplate;
import io.zz.member.coupon.service.CouponTemplateService;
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

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 优惠券模板管理端接口。
 * 类型参数全部走 config JSON，新增配置项不需要改表结构；
 * 模板编码与已发放数量由后端维护，前端不传。
 */
@RestController
@RequestMapping("/coupon/template")
@RequiredArgsConstructor
public class CouponTemplateController {
    private final CouponTemplateService couponTemplateService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        // types[].ext 带 configClass 与 fields，前端按类型动态渲染配置表单
        List<WebOption> types = Arrays.stream(CouponTemplate.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .ext(Map.of(
                                "configClass", e.getConfigClass().getSimpleName(),
                                "fields", ConfigFieldUtils.getConfigFields(e.getConfigClass())))
                        .build())
                .toList();
        List<WebOption> grantTypes = Arrays.stream(CouponTemplate.GrantType.values())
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
    public IPage<CouponTemplateService.CouponTemplateDTO> page(@RequestBody CouponTemplateService.PageReq req) {
        return couponTemplateService.page(req);
    }

    @PostMapping("/list")
    public List<CouponTemplateService.CouponTemplateDTO> list(@RequestBody CouponTemplateService.ListReq req) {
        return couponTemplateService.list(req);
    }

    @PostMapping("/detail")
    public CouponTemplateService.CouponTemplateDTO detail(@RequestBody CouponTemplateService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return couponTemplateService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public CouponTemplateService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return couponTemplateService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody CouponTemplateService.StatReq req) {
        return couponTemplateService.stat(req);
    }

    /**
     * HTTP 层请求体：config 按 type 传对应结构的 JSON（字段见 web-options 的 types[].ext.fields）。
     */
    @Data
    static class UpsertReq {
        Long id;
        String name;
        CouponTemplate.Type type;
        CouponTemplate.GrantType grantType;
        String description;
        Map<String, Object> config;
        Integer totalCount;
        Integer perMemberLimit;
        Integer validDays;
        LocalDateTime grantStartTime;
        LocalDateTime grantEndTime;
        EnableEnum status;
        List<String> updateNullFields;

        public CouponTemplateService.UpsertReq toReq(WebOperator operator) {
            return CouponTemplateService.UpsertReq.builder()
                    .template(CouponTemplate.builder()
                            .id(id)
                            .name(name)
                            .type(type)
                            .grantType(grantType)
                            .description(description)
                            .config(config)
                            .totalCount(totalCount)
                            .perMemberLimit(perMemberLimit)
                            .validDays(validDays)
                            .grantStartTime(grantStartTime)
                            .grantEndTime(grantEndTime)
                            .status(status)
                            .build())
                    .updateNullFields(updateNullFields)
                    .scene("更新优惠券模板")
                    .operator(operator)
                    .build();
        }
    }
}
