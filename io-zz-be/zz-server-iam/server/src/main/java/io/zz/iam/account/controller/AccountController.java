package io.zz.iam.account.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.DomainType;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.GenderEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.iam.app.service.AppService;
import io.zz.iam.account.entity.Account;
import io.zz.iam.account.entity.AccountProfile;
import io.zz.iam.account.service.AccountService;
import lombok.*;
import org.apache.commons.lang3.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 账号Controller
 */
@RestController
@RequestMapping("/account")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;
    private final AppService appService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("genders", Arrays.stream(GenderEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .collect(Collectors.toList()));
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
        req.setNeedPlain(true);
        return accountService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public AccountService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return accountService.upsert(req.toReq(operator, resolveAppId(req)));
    }

    /**
     * 所属应用解析：跨服务调用只持有 appCode（如 ecs-server 按当前应用开通登录账号），
     * 这里统一转成 appId；都为空时交由 AccountService 校验报错。
     */
    private Long resolveAppId(UpsertReq req) {
        if (req.getAppId() != null || StringUtils.isBlank(req.getAppCode())) {
            return req.getAppId();
        }
        return Optional.ofNullable(appService.getByCode(req.getAppCode()))
                .map(AppService.AppDTO::getId)
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("应用不存在: " + req.getAppCode()));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody AccountService.StatReq req) {
        return accountService.stat(req);
    }

    @Data
    static class UpsertReq {
        Long id;
        String accountName;
        String password;
        String email;
        String phone;
        Long appId;
        /**
         * 所属应用编码，跨服务调用时替代 appId（见 {@link #resolveAppId}）
         */
        String appCode;
        /**
         * 关联对象领域类型；为空默认 EMPLOYEE
         */
        DomainType domainType;
        /**
         * 关联对象ID；domainType = EMPLOYEE 时为 md_person.id
         */
        Long domainId;
        EnableEnum status;
        List<Long> roleIds;
        Map<AccountProfile.ProfileType, AccountProfile> profiles;
        boolean resetPassword;

        public AccountService.UpsertReq toReq(WebOperator operator, Long resolvedAppId) {
            return AccountService.UpsertReq.builder()
                    .account(Account.builder()
                            .id(id)
                            .accountName(accountName)
                            .password(password)
                            .email(email)
                            .phone(phone)
                            .appId(resolvedAppId)
                            .domainType(domainType)
                            .domainId(domainId)
                            .status(status)
                            .build())
                    .roleIds(roleIds)
                    .profiles(profiles)
                    .resetPassword(resetPassword)
                    .operator(operator)
                    .build();
        }
    }
}
