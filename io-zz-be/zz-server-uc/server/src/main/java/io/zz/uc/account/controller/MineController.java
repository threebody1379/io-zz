package io.zz.uc.account.controller;

import com.google.common.collect.Streams;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.uc.UcResultCode;
import io.zz.uc.app.service.AppService;
import io.zz.uc.permission.entity.Role;
import io.zz.uc.permission.service.ResourceService;
import io.zz.uc.permission.service.RoleService;
import io.zz.uc.account.entity.AccountSession;
import io.zz.uc.account.service.AccountProfileService;
import io.zz.uc.account.service.AccountService;
import io.zz.uc.account.service.AccountSessionService;
import io.zz.uc.account.service.profile.AccountProfileProcessor;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 账号Controller
 */
@RestController
@RequestMapping("/mine")
@RequiredArgsConstructor
public class MineController {
    private final AccountService userService;
    private final ResourceService resourceService;
    private final RoleService roleService;
    private final AppService appService;
    private final AccountSessionService userSessionService;
    private final AccountProfileService userProfileService;

    @PostMapping("")
    public AccountService.AccountDTO detail(@NotNull ZzAccount zzUser) {
        return userService.list(AccountService.ListReq.builder()
                        .id(zzUser.getAccountId())
                        .status(EnableEnum.ENABLE)
                        .needOrg(true)
                        .needRoles(true)
                        .needPosts(true)
                        .needPlain(true)
                        .build()).stream().findFirst()
                .orElseThrow(UcResultCode.ACCOUNT_NOT_FOUND::toException);
    }

    /**
     * 当前登录用户在指定应用下拥有的资源树（菜单）
     */
    @PostMapping("/resource")
    public List<ResourceService.ResourceTreeNodeDTO> resource(@NotNull ZzAccount zzUser) {
        AccountService.AccountDTO user = userService.list(AccountService.ListReq.builder()
                        .id(zzUser.getAccountId())
                        .needRoles(true)
                        .status(EnableEnum.ENABLE)
                        .build()).stream().findFirst()
                .orElseThrow(UcResultCode.ACCOUNT_NOT_FOUND::toException);

        Set<Long> roleIds = roleService.listUserRoles(Set.of(user.getId())).getOrDefault(user.getId(), List.of())
                .stream().map(Role::getId).collect(Collectors.toSet());
        if (roleIds.isEmpty()) {
            return List.of();
        }
        AppService.AppDTO app = appService.list(AppService.ListReq.builder()
                        .code(zzUser.getAppCode())
                        .build()).stream().findFirst()
                .orElseThrow(UcResultCode.APP_NOT_FOUND::toException);
        Set<Long> resourceIds = roleService.list(RoleService.ListReq.builder()
                        .ids(roleIds)
                        .status(EnableEnum.ENABLE)
                        .needResourceIds(true)
                        .build()).stream()
                .flatMap(role -> Optional.ofNullable(role.getResourceIds()).orElse(List.of()).stream())
                .collect(Collectors.toSet());
        if (resourceIds.isEmpty()) {
            return List.of();
        }

        return resourceService.tree(ResourceService.TreeReq.builder()
                .ids(resourceIds)
                .appId(app.getId())
                .status(EnableEnum.ENABLE)
                .build());

    }

    @PostMapping("/logout")
    public void logout(@NotNull ZzAccount zzUser) {
        userSessionService.upsert(AccountSessionService.UpsertReq.builder()
                .userSession(AccountSession.builder()
                        .id(zzUser.getSessionId())
                        .status(AccountSession.Status.LOGGED_OUT)
                        .build())
                .operator(zzUser.toOperator())
                .build());
    }

    /**
     * 确保能够更新
     */
    @PostMapping("/profile/update/ensure")
    public void updatePassword(@NotNull ZzAccount zzUser,
                               @RequestBody @Validated Map<String, Object> req) {
        List<AccountProfileProcessor.Action> actions = getActions(req);
        Zssert.checkNotEmpty(actions, "操作不能为空");

        userProfileService.process(AccountProfileService.ProcessorParam.builder()
                .mode(AccountProfileService.ProcessorParam.ProcessMode.ENSURE)
                .actions(actions)
                .params(req)
                .scene("用户更新资料")
                .operator(zzUser.toOperator())
                .build());
    }

    /**
     * 修改当前登录用户的登录密码
     */
    @PostMapping("/profile/update")
    public void updateProfile(@NotNull ZzAccount zzUser,
                              @RequestBody @Validated Map<String, Object> req) {

        List<AccountProfileProcessor.Action> actions = getActions(req);
        Zssert.checkNotEmpty(actions, "操作不能为空");

        userProfileService.process(AccountProfileService.ProcessorParam.builder()
                .mode(AccountProfileService.ProcessorParam.ProcessMode.PROCESS)
                .actions(actions)
                .params(req)
                .scene("用户更新资料")
                .operator(zzUser.toOperator())
                .build());
    }

    private List<AccountProfileProcessor.Action> getActions(Map<String, Object> req) {
        Stream<AccountProfileProcessor.Action> action = Optional.ofNullable(req.get("action"))
                .map(e -> AccountProfileProcessor.Action.valueOf(e.toString())).stream();
        Stream<AccountProfileProcessor.Action> actions = Optional.ofNullable(req.get("actions"))
                .map(e -> JsonUtil.toObjectList(JsonUtil.toJsonString(e), AccountProfileProcessor.Action.class).stream())
                .orElse(Stream.empty());

        return Streams.concat(actions, action)
                .sorted(Comparator.comparing(AccountProfileProcessor.Action::getPriority))
                .toList();
    }
}
