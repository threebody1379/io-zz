package io.zz.infra.shorturl.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.shorturl.ShortUrlApi;
import io.zz.infra.shorturl.entity.ShortUrl;
import io.zz.infra.shorturl.service.ShortUrlRuleService;
import io.zz.infra.shorturl.service.ShortUrlService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.context.ZzContext;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.support.web.context.IgnoreAuth;
import io.zz.support.web.log.ApiOplog;
import io.zz.support.web.log.IgnoreApiConsoleLog;
import io.zz.support.web.log.IgnoreType;
import jakarta.servlet.http.HttpServletResponse;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static io.zz.infra.shorturl.entity.ShortUrl.SHOR_CODE_PATH_PREFIX;

@RestController
@RequestMapping("/short-url")
@RequiredArgsConstructor
public class ShortUrlController implements ShortUrlApi {
    private final ShortUrlService shortUrlService;
    private final ShortUrlRuleService shortUrlRuleService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of();
    }

    @PostMapping("/page")
    public IPage<ShortUrlService.ShortUrlDTO> page(@RequestBody ShortUrlService.PageReq req) {
        return shortUrlService.page(req);
    }

    @PostMapping("/list")
    public List<ShortUrlService.ShortUrlDTO> list(@RequestBody ShortUrlService.ListReq req) {
        return shortUrlService.list(req);
    }

    @PostMapping("/detail")
    public ShortUrlService.ShortUrlDTO detail(@RequestBody ShortUrlService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedUrl(true);
        return shortUrlService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @Override
    @PostMapping("/get")
    public GetResp get(@RequestBody @Validated GetReq req) {
        return shortUrlService.get(req, ZzContext.getAccountOpt().map(ZzAccount::toOperator).orElse(WebOperator.SYS));
    }

    @IgnoreAuth
    @IgnoreApiConsoleLog
    @ApiOplog(ignoreTypes = {IgnoreType.BOTH})
    @GetMapping(SHOR_CODE_PATH_PREFIX + "/{shortUrlCode:[-0-9a-zA-Z]+$}")
    public void redirect(@PathVariable String shortUrlCode, HttpServletResponse response) throws java.io.IOException {
        String target = shortUrlService.resolveRedirect(shortUrlCode);
        response.sendRedirect(target);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String ruleCode;
        String path;
        String shortCode;
        Long accessCount;
        LocalDateTime openTime;
        LocalDateTime closeTime;

        public ShortUrlService.UpsertReq toReq(WebOperator operator) {
            return ShortUrlService.UpsertReq.builder()
                    .shortUrl(ShortUrl.builder()
                            .id(id)
                            .ruleCode(ruleCode)
                            .path(path)
                            .shortCode(shortCode)
                            .accessCount(accessCount)
                            .openTime(openTime)
                            .closeTime(closeTime)
                            .build())
                    .scene("更新短链")
                    .operator(operator)
                    .build();
        }
    }
}
