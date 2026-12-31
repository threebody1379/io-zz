package io.zz.sns.external.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.service.AccountService;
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
 * SNS 账号主档接口；服务内路径 /account/**，网关前缀 /sns/**。
 */
@RestController
@RequestMapping("/account")
@RequiredArgsConstructor
public class AccountController {
    private final AccountService accountService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        // accountTypes[].ext 带配置类与字段元数据，前端按账号类型动态渲染 config 表单
        List<WebOption> platforms = Arrays.stream(Account.Platform.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> accountTypes = Arrays.stream(Account.AccountType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .ext(Map.of(
                                "configClass", e.getConfigClass().getSimpleName(),
                                "fields", ConfigFieldUtils.getConfigFields(e.getConfigClass())))
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("platforms", platforms, "accountTypes", accountTypes, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<AccountService.AccountDTO> page(@RequestBody AccountService.PageReq req) {
        return accountService.page(req);
    }

    @PostMapping("/list")
    public List<AccountService.AccountDTO> list(@RequestBody AccountService.ListReq req) {
        return accountService.list(req);
    }

    @PostMapping("/detail")
    public AccountService.AccountDTO detail(@RequestBody AccountService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return accountService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public AccountService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return accountService.upsert(req.toReq(operator));
    }

    /** HTTP 层请求体：审计字段不入库，操作人由 WebOperatorResolver 注入 */
    @Data
    static class UpsertReq {
        Long id;
        Account.Platform platform;
        Account.AccountType accountType;
        String platformAccountId;
        String appId;
        String appSecret;
        String nickname;
        String avatarUrl;
        EnableEnum status;
        Map<String, Object> config;
        String remark;
        /** 需要显式置空的实体属性名，如 ["config", "remark"] */
        List<String> updateNullFields;

        public AccountService.UpsertReq toReq(WebOperator operator) {
            return AccountService.UpsertReq.builder()
                    .account(Account.builder()
                            .id(id)
                            .platform(platform)
                            .accountType(accountType)
                            .platformAccountId(platformAccountId)
                            .appId(appId)
                            .appSecret(appSecret)
                            .nickname(nickname)
                            .avatarUrl(avatarUrl)
                            .status(status)
                            .config(config)
                            .remark(remark)
                            .build())
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }
}
