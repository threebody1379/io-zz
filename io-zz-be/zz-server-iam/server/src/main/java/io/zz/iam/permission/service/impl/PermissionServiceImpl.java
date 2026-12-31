package io.zz.iam.permission.service.impl;

import io.zz.support.common.cloud.PermissionClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.context.ZzContext;
import io.zz.iam.IamResultCode;
import io.zz.iam.permission.entity.Resource;
import io.zz.iam.permission.entity.Role;
import io.zz.iam.permission.service.PermissionService;
import io.zz.iam.permission.service.RoleService;
import io.zz.iam.account.service.AccountService;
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

    private final AccountService accountService;
    private final RoleService roleService;

    @Override
    public PermissionClient.PermissionVO getPermission(Long accountId) {
        if (accountId == null) {
            accountId = ZzContext.getAccountOrThrow().getAccountId();
        }

        AccountService.AccountDTO account = accountService.list(AccountService.ListReq.builder()
                        .id(accountId)
                        .needRoles(true)
                        .status(EnableEnum.ENABLE)
                        .build()).stream().findFirst()
                .orElseThrow(IamResultCode.ACCOUNT_NOT_FOUND::toException);

        Set<Long> roleIds = roleService.listAccountRoles(Set.of(account.getId())).getOrDefault(account.getId(), List.of())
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
                .roles(account.getRoles().stream().map(Role::getCode).collect(Collectors.toSet()))
                .resources(resourcePermissions)
                .build();
    }
}
