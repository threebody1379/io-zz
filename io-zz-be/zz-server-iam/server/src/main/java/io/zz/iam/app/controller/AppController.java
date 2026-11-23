package io.zz.iam.app.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.DomainType;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.OsEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.iam.app.entity.App;
import io.zz.iam.app.entity.AppItem;
import io.zz.iam.app.service.AppService;
import io.zz.iam.sso.login.LoginType;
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
import java.util.stream.Collectors;

/**
 * 应用Controller
 */
@RestController
@RequestMapping("/app")
@RequiredArgsConstructor
public class AppController {
    private final AppService appService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of(
                "loginTypes", Arrays.stream(LoginType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "oses", Arrays.stream(OsEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "domainTypes", Arrays.stream(DomainType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "itemOses", Arrays.stream(OsEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<AppService.AppDTO> page(@RequestBody AppService.PageReq req) {
        return appService.page(req);
    }

    @PostMapping("/list")
    public List<AppService.AppDTO> list(@RequestBody AppService.ListReq req) {
        return appService.list(req);
    }

    @PostMapping("/detail")
    public AppService.AppDTO detail(@RequestBody AppService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return appService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody AppService.StatReq req) {
        return appService.stat(req);
    }

    @PostMapping("/upsert")
    public AppService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return appService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        DomainType domainType;
        String appSecret;
        Set<LoginType> allowLoginTypes;
        Integer accessTokenTtl;
        Integer refreshTokenTtl;
        EnableEnum status;
        List<AppItem> items;

        public AppService.UpsertReq toReq(WebOperator operator) {
            return AppService.UpsertReq.builder()
                    .app(App.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .domainType(domainType)
                            .appSecret(appSecret)
                            .allowLoginTypes(allowLoginTypes)
                            .accessTokenTtl(accessTokenTtl)
                            .refreshTokenTtl(refreshTokenTtl)
                            .status(status)
                            .build())
                    .items(items)
                    .operator(operator)
                    .build();
        }
    }
}
