package io.zz.uc.user.controller;

import com.google.common.collect.Streams;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.context.ZzUser;
import io.zz.uc.UcResultCode;
import io.zz.uc.app.service.AppService;
import io.zz.uc.permission.entity.Role;
import io.zz.uc.permission.service.ResourceService;
import io.zz.uc.permission.service.RoleService;
import io.zz.uc.user.entity.UserSession;
import io.zz.uc.user.service.UserProfileService;
import io.zz.uc.user.service.UserService;
import io.zz.uc.user.service.UserSessionService;
import io.zz.uc.user.service.profile.UserProfileProcessor;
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
 * 用户Controller
 */
@RestController
@RequestMapping("/mine")
@RequiredArgsConstructor
public class MineController {
    private final UserService userService;
    private final ResourceService resourceService;
    private final RoleService roleService;
    private final AppService appService;
    private final UserSessionService userSessionService;
    private final UserProfileService userProfileService;

    @PostMapping("")
    public UserService.UserDTO detail(@NotNull ZzUser zzUser) {
        return userService.list(UserService.ListReq.builder()
                        .id(zzUser.getId())
                        .status(EnableEnum.ENABLE)
                        .needOrg(true)
                        .needRoles(true)
                        .needPosts(true)
                        .needPlain(true)
                        .build()).stream().findFirst()
                .orElseThrow(UcResultCode.USER_NOT_FOUND::toException);
    }

    /**
     * 当前登录用户在指定应用下拥有的资源树（菜单）
     */
    @PostMapping("/resource")
    public List<ResourceService.ResourceTreeNodeDTO> resource(@NotNull ZzUser zzUser) {
        UserService.UserDTO user = userService.list(UserService.ListReq.builder()
                        .id(zzUser.getId())
                        .needRoles(true)
                        .status(EnableEnum.ENABLE)
                        .build()).stream().findFirst()
                .orElseThrow(UcResultCode.USER_NOT_FOUND::toException);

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
    public void logout(@NotNull ZzUser zzUser) {
        userSessionService.upsert(UserSessionService.UpsertReq.builder()
                .userSession(UserSession.builder()
                        .id(zzUser.getSessionId())
                        .status(UserSession.Status.LOGGED_OUT)
                        .build())
                .operator(zzUser.toOperator())
                .build());
    }

    /**
     * 确保能够更新
     */
    @PostMapping("/profile/update/ensure")
    public void updatePassword(@NotNull ZzUser zzUser,
                               @RequestBody @Validated Map<String, Object> req) {
        List<UserProfileProcessor.Action> actions = getActions(req);
        Zssert.checkNotEmpty(actions, "操作不能为空");

        userProfileService.process(UserProfileService.ProcessorParam.builder()
                .mode(UserProfileService.ProcessorParam.ProcessMode.ENSURE)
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
    public void updateProfile(@NotNull ZzUser zzUser,
                              @RequestBody @Validated Map<String, Object> req) {

        List<UserProfileProcessor.Action> actions = getActions(req);
        Zssert.checkNotEmpty(actions, "操作不能为空");

        userProfileService.process(UserProfileService.ProcessorParam.builder()
                .mode(UserProfileService.ProcessorParam.ProcessMode.PROCESS)
                .actions(actions)
                .params(req)
                .scene("用户更新资料")
                .operator(zzUser.toOperator())
                .build());
    }

    private List<UserProfileProcessor.Action> getActions(Map<String, Object> req) {
        Stream<UserProfileProcessor.Action> action = Optional.ofNullable(req.get("action"))
                .map(e -> UserProfileProcessor.Action.valueOf(e.toString())).stream();
        Stream<UserProfileProcessor.Action> actions = Optional.ofNullable(req.get("actions"))
                .map(e -> JsonUtil.toObjectList(JsonUtil.toJsonString(e), UserProfileProcessor.Action.class).stream())
                .orElse(Stream.empty());

        return Streams.concat(actions, action)
                .sorted(Comparator.comparing(UserProfileProcessor.Action::getPriority))
                .toList();
    }
}
