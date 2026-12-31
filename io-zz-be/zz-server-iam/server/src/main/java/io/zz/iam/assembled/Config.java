package io.zz.iam.assembled;

import io.zz.support.cloud.clients.impl.PermissionClientImpl;
import io.zz.support.common.cloud.PermissionClient;
import io.zz.iam.permission.service.PermissionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 组装 iam 对外/对内共用的基础服务。
 * <p>
 * 内部使用的 {@link PermissionClient} 直接走 {@link PermissionService}（DB 读取，逻辑与
 * {@code /permission/get} 一致），避免 iam 内部再发起一次 HTTP 自调用；
 * 跨服务调用方则使用 cloud-support-lib 中基于 {@code PermissionApi} 的 HTTP 客户端。
 */
@Slf4j
@Configuration
public class Config {

    @Bean
    public PermissionClient permissionClient(PermissionService permissionService) {
        return PermissionClientImpl.builder()
                .supplier(permissionService::getPermission)
                .build();
    }
}
