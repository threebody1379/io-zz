package io.zz.uc.permission.service.impl;

import io.zz.support.common.cloud.PermissionClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.context.ZzContext;
import io.zz.uc.UcResultCode;
import io.zz.uc.permission.entity.Resource;
import io.zz.uc.permission.entity.Role;
import io.zz.uc.permission.service.PermissionService;
import io.zz.uc.permission.service.RoleService;
import io.zz.uc.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionServiceImpl implements PermissionService {

    private final UserService userService;
    private final RoleService roleService;

    @Override
    public PermissionClient.PermissionVO getPermission(Long userId) {
        if (userId == null) {
            userId = ZzContext.getUserOrThrow().getId();
        }

        UserService.UserDTO user = userService.list(UserService.ListReq.builder()
                        .id(userId)
                        .needRoles(true)
                        .status(EnableEnum.ENABLE)
                        .build()).stream().findFirst()
                .orElseThrow(UcResultCode.USER_NOT_FOUND::toException);

        Set<Long> roleIds = roleService.listUserRoles(Set.of(user.getId())).getOrDefault(user.getId(), List.of())
                .stream().map(Role::getId).collect(Collectors.toSet());
        if (roleIds.isEmpty()) {
            return PermissionClient.PermissionVO.EMPTY;
        }

        Set<String> resourcePermissions = roleService.list(RoleService.ListReq.builder()
                        .ids(roleIds)
                        .status(EnableEnum.ENABLE)
                        .needResourceIds(true)
                        .needResources(true)
                        .build()).stream()
                .flatMap(role -> Optional.ofNullable(role.getResources()).orElse(List.of()).stream())
                .map(Resource::getPermission)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toSet());

        return PermissionClient.PermissionVO.builder()
                .roles(user.getRoles().stream().map(Role::getCode).collect(Collectors.toSet()))
                .resources(resourcePermissions)
                .build();
    }
}
