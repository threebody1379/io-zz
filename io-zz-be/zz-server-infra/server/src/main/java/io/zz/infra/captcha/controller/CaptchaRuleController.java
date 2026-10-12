package io.zz.infra.captcha.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.captcha.entity.CaptchaRule;
import io.zz.infra.captcha.service.CaptchaRuleService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.toolkit.RateLimitRule;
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
 * 验证码规则管理端接口：配置各业务场景的发送通道/位数/有效期等。
 */
@RestController
@RequestMapping("/captcha/rule")
@RequiredArgsConstructor
public class CaptchaRuleController {
    private final CaptchaRuleService captchaRuleService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> types = Arrays.stream(CaptchaRule.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("types", types);
    }

    @PostMapping("/page")
    public IPage<CaptchaRuleService.CaptchaRuleDTO> page(@RequestBody CaptchaRuleService.PageReq req) {
        return captchaRuleService.page(req);
    }

    @PostMapping("/list")
    public List<CaptchaRuleService.CaptchaRuleDTO> list(@RequestBody CaptchaRuleService.ListReq req) {
        return captchaRuleService.list(req);
    }

    @PostMapping("/detail")
    public CaptchaRuleService.CaptchaRuleDTO detail(@RequestBody CaptchaRuleService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return captchaRuleService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public CaptchaRuleService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return captchaRuleService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        CaptchaRule.Type type;
        String templateCode;
        RateLimitRule limitRule;
        Integer digit;
        Long expireSeconds;

        public CaptchaRuleService.UpsertReq toReq(WebOperator operator) {
            return CaptchaRuleService.UpsertReq.builder()
                    .rule(CaptchaRule.builder()
                            .id(id)
                            .code(code)
                            .type(type)
                            .templateCode(templateCode)
                            .limitRule(limitRule)
                            .digit(digit)
                            .expireSeconds(expireSeconds)
                            .build())
                    .scene("更新验证码规则")
                    .operator(operator)
                    .build();
        }
    }
}
