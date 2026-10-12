package io.zz.infra.shorturl.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.shorturl.entity.ShortUrlRule;
import io.zz.infra.shorturl.service.ShortUrlRuleService;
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

@RestController
@RequestMapping("/short-url-rule")
@RequiredArgsConstructor
public class ShortUrlRuleController {
    private final ShortUrlRuleService shortUrlRuleService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> status = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("status", status);
    }

    @PostMapping("/page")
    public IPage<ShortUrlRuleService.ShortUrlRuleDTO> page(@RequestBody ShortUrlRuleService.PageReq req) {
        return shortUrlRuleService.page(req);
    }

    @PostMapping("/list")
    public List<ShortUrlRuleService.ShortUrlRuleDTO> list(@RequestBody ShortUrlRuleService.ListReq req) {
        return shortUrlRuleService.list(req);
    }

    @PostMapping("/detail")
    public ShortUrlRuleService.ShortUrlRuleDTO detail(@RequestBody ShortUrlRuleService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return shortUrlRuleService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public ShortUrlRuleService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return shortUrlRuleService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String shortCodeHost;
        String originalHost;
        Long expireSec;
        Integer maxAccessLimit;
        EnableEnum status;

        public ShortUrlRuleService.UpsertReq toReq(WebOperator operator) {
            return ShortUrlRuleService.UpsertReq.builder()
                    .shortUrlRule(ShortUrlRule.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .shortCodeHost(shortCodeHost)
                            .originalHost(originalHost)
                            .expireSec(expireSec)
                            .maxAccessLimit(maxAccessLimit)
                            .status(status)
                            .build())
                    .scene("更新短链规则")
                    .operator(operator)
                    .build();
        }
    }
}
