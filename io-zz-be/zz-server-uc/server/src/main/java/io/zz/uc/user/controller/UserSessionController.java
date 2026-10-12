package io.zz.uc.user.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.OsEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.uc.sso.login.LoginType;
import io.zz.uc.user.entity.UserSession;
import io.zz.uc.user.service.UserSessionService;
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
 * 用户会话Controller（登录/刷新会话管理：查询、强制退出）
 */
@RestController
@RequestMapping("/user-session")
@RequiredArgsConstructor
public class UserSessionController {
    private final UserSessionService userSessionService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of(
                "sessionStatuses", Arrays.stream(UserSession.Status.values())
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
    public IPage<UserSessionService.UserSessionDTO> page(@RequestBody UserSessionService.PageReq req) {
        return userSessionService.page(req);
    }

    @PostMapping("/list")
    public List<UserSessionService.UserSessionDTO> list(@RequestBody UserSessionService.ListReq req) {
        return userSessionService.list(req);
    }

    @PostMapping("/detail")
    public UserSessionService.UserSessionDTO detail(@RequestBody UserSessionService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return userSessionService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public UserSessionService.UpsertDTO upsert(@RequestBody UpsertReq req, WebOperator operator) {
        return userSessionService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody UserSessionService.StatReq req) {
        return userSessionService.stat(req);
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
        UserSession.Status status;

        public UserSessionService.UpsertReq toReq(WebOperator operator) {
            return UserSessionService.UpsertReq.builder()
                    .userSession(UserSession.builder()
                            .id(id)
                            .status(status)
                            .build())
                    .operator(operator)
                    .build();
        }
    }
}
