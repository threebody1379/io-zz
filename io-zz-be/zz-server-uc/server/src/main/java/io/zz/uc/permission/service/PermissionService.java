package io.zz.uc.permission.service;

import io.zz.support.common.cloud.PermissionClient;

/**
 * 用户角色/权限查询。逻辑与 {@code PermissionController} 的 {@code /permission/get} 一致，
 * 抽成独立 Service 便于 {@code PermissionController} 合并进 {@code RoleController} 复用，
 * 同时也供 uc 内部（{@code io.zz.uc.assembled.Config} 注册的 {@code PermissionClient}）直接调用。
 */
public interface PermissionService {

    /**
     * 查询指定用户的角色与权限；accountId 为空时取当前上下文用户
     */
    PermissionClient.PermissionVO getPermission(Long accountId);
}
