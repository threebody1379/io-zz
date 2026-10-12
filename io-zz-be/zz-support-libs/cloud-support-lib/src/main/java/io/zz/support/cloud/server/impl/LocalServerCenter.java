package io.zz.support.cloud.server.impl;

import io.zz.support.cloud.config.CloudProperties;
import io.zz.support.cloud.server.Server;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Objects;

/**
 * 基于本地静态配置的服务中心。
 * <p>
 * 服务实例信息来自配置项 {@code io.zz.support.cloud.servers}，不依赖注册中心，
 * 适合本地联调或无 Nacos 的场景。
 */
@RequiredArgsConstructor
public class LocalServerCenter extends AbstractServerCenter {

    private final CloudProperties cloudProperties;

    @Override
    public Server getServer(String servername) {
        List<Server> servers = cloudProperties.getServers();
        if (servers == null || servers.isEmpty()) {
            return null;
        }
        return servers.stream()
                .filter(server -> Objects.equals(servername, server.getServername()))
                .findFirst()
                .orElse(null);
    }

    @Override
    public List<Server> listAll() {
        List<Server> servers = cloudProperties.getServers();
        return servers == null ? List.of() : servers;
    }
}
