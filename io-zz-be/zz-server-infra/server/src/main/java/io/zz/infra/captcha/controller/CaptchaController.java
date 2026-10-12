package io.zz.infra.captcha.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.captcha.entity.Captcha;
import io.zz.infra.captcha.service.CaptchaService;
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

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 验证码记录管理端接口：查询/维护已下发的验证码。
 */
@RestController
@RequestMapping("/captcha")
@RequiredArgsConstructor
public class CaptchaController {
    private final CaptchaService captchaService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(Captcha.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<CaptchaService.CaptchaDTO> page(@RequestBody CaptchaService.PageReq req) {
        return captchaService.page(req);
    }

    @PostMapping("/list")
    public List<CaptchaService.CaptchaDTO> list(@RequestBody CaptchaService.ListReq req) {
        return captchaService.list(req);
    }

    @PostMapping("/detail")
    public CaptchaService.CaptchaDTO detail(@RequestBody CaptchaService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return captchaService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public CaptchaService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return captchaService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String ruleCode;
        String recipient;
        Captcha.Status status;
        String code;
        LocalDateTime expireTime;

        public CaptchaService.UpsertReq toReq(WebOperator operator) {
            return CaptchaService.UpsertReq.builder()
                    .captcha(Captcha.builder()
                            .id(id)
                            .ruleCode(ruleCode)
                            .recipient(recipient)
                            .status(status)
                            .code(code)
                            .expireTime(expireTime)
                            .build())
                    .scene("更新验证码记录")
                    .operator(operator)
                    .build();
        }
    }
}
