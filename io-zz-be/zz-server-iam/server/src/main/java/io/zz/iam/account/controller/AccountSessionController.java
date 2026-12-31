package io.zz.iam.account.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.OsEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.iam.sso.login.LoginType;
import io.zz.iam.account.entity.AccountSession;
import io.zz.iam.account.service.AccountSessionService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 账号会话Controller（登录/刷新会话管理：查询、强制退出）
 */
@RestController
@RequestMapping("/account-session")
@RequiredArgsConstructor
public class AccountSessionController {
    private final AccountSessionService accountSessionService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of(
                "sessionStatuses", Arrays.stream(AccountSession.Status.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "loginTypes", Arrays.stream(LoginType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "loginOss", Arrays.stream(OsEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList())
        );
    }

    @PostMapping("/page")
    public IPage<AccountSessionService.AccountSessionDTO> page(@RequestBody AccountSessionService.PageReq req) {
        return accountSessionService.page(req);
    }

    @PostMapping("/list")
    public List<AccountSessionService.AccountSessionDTO> list(@RequestBody AccountSessionService.ListReq req) {
        return accountSessionService.list(req);
    }

    @PostMapping("/detail")
    public AccountSessionService.AccountSessionDTO detail(@RequestBody AccountSessionService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return accountSessionService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public AccountSessionService.UpsertDTO upsert(@RequestBody UpsertReq req, WebOperator operator) {
        return accountSessionService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody AccountSessionService.StatReq req) {
        return accountSessionService.stat(req);
    }

    @Data
    static class UpsertReq {
        /**
         * 会话ID
         */
        Long id;
        /**
         * 目标状态，仅支持 LOGGED_OUT（强制退出）
         */
        AccountSession.Status status;

        public AccountSessionService.UpsertReq toReq(WebOperator operator) {
            return AccountSessionService.UpsertReq.builder()
                    .accountSession(AccountSession.builder()
                            .id(id)
                            .status(status)
                            .build())
                    .operator(operator)
                    .build();
        }
    }
}
