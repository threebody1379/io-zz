package io.zz.iam.permission.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.DataScopeEnum;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.cloud.PermissionClient;
import io.zz.support.common.web.WebOption;
import io.zz.iam.permission.PermissionApi;
import io.zz.iam.permission.entity.Role;
import io.zz.iam.permission.service.PermissionService;
import io.zz.iam.permission.service.RoleService;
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
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 角色Controller
 */
@RestController
@RequestMapping("/role")
@RequiredArgsConstructor
public class RoleController {
    private final RoleService roleService;
    private final PermissionService permissionService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of(
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "dataScopes", Arrays.stream(DataScopeEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()),
                "features", Arrays.stream(Role.Feature.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                        .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<RoleService.RoleDTO> page(@RequestBody RoleService.PageReq req) {
        return roleService.page(req);
    }

    @PostMapping("/list")
    public List<RoleService.RoleDTO> list(@RequestBody RoleService.ListReq req) {
        return roleService.list(req);
    }

    @PostMapping("/tree")
    public List<RoleService.RoleTreeNodeDTO> tree(@RequestBody RoleService.TreeReq req) {
        return roleService.tree(req);
    }

    @PostMapping("/detail")
    public RoleService.RoleDTO detail(@RequestBody RoleService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return roleService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody RoleService.StatReq req) {
        return roleService.stat(req);
    }

    @PostMapping("/upsert")
    public RoleService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return roleService.upsert(req.toReq(operator));
    }

    /**
     * 账户角色/权限查询（原 {@code PermissionController} 合并而来）
     */
    @PostMapping("/permission/get")
    public PermissionClient.PermissionVO getPermission(@RequestBody PermissionApi.GetPermissionReq req) {
        Long accountId = Optional.ofNullable(req).map(PermissionApi.GetPermissionReq::getAccountId).orElse(null);
        return permissionService.getPermission(accountId);
    }

    @Data
    static class UpsertReq {
        Long id;
        Long parentId;
        String name;
        String code;
        Integer priority;
        EnableEnum status;
        DataScopeEnum dataScope;
        List<Long> dataScopeOrgIds;
        List<Long> resourceIds;
        Set<Role.Feature> enabledFeatures;
        Set<Role.Feature> disabledFeatures;

        public RoleService.UpsertReq toReq(WebOperator operator) {
            return RoleService.UpsertReq.builder()
                    .role(Role.builder()
                            .id(id)
                            .parentId(parentId)
                            .name(name)
                            .code(code)
                            .priority(priority)
                            .status(status)
                            .dataScope(dataScope)
                            .dataScopeOrgIds(dataScopeOrgIds)
                            .build())
                    .resourceIds(resourceIds)
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .operator(operator)
                    .build();
        }
    }
}
