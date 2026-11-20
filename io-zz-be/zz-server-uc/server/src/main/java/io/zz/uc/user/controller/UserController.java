package io.zz.uc.user.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.GenderEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.uc.app.service.AppService;
import io.zz.uc.user.entity.User;
import io.zz.uc.user.entity.UserProfile;
import io.zz.uc.user.service.UserService;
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
 * 用户Controller
 */
@RestController
@RequestMapping("/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final AppService appService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("genders", Arrays.stream(GenderEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<UserService.UserDTO> page(@RequestBody UserService.PageReq req) {
        return userService.page(req);
    }

    @PostMapping("/list")
    public List<UserService.UserDTO> list(@RequestBody UserService.ListReq req) {
        return userService.list(req);
    }

    @PostMapping("/detail")
    public UserService.UserDTO detail(@RequestBody UserService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedPlain(true);
        return userService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public UserService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return userService.upsert(req.toReq(operator, resolveAppId(req)));
    }

    /**
     * 所属应用解析：跨服务调用只持有 appCode（如 ecs-server 按当前应用开通登录账号），
     * 这里统一转成 appId；都为空时交由 UserService 校验报错。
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
    public List<Map<String, Object>> stat(@RequestBody UserService.StatReq req) {
        return userService.stat(req);
    }

    @Data
    static class UpsertReq {
        Long id;
        String username;
        String password;
        String email;
        String phone;
        Long appId;
        /**
         * 所属应用编码，跨服务调用时替代 appId（见 {@link #resolveAppId}）
         */
        String appCode;
        /**
         * 关联主数据人员ID；姓名/头像/部门/岗位由人员主数据维护
         */
        Long personId;
        EnableEnum status;
        List<Long> roleIds;
        Map<UserProfile.ProfileType, UserProfile> profiles;
        boolean resetPassword;

        public UserService.UpsertReq toReq(WebOperator operator, Long resolvedAppId) {
            return UserService.UpsertReq.builder()
                    .user(User.builder()
                            .id(id)
                            .username(username)
                            .password(password)
                            .email(email)
                            .phone(phone)
                            .appId(resolvedAppId)
                            .personId(personId)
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
