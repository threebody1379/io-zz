package io.zz.support.cloud.server.impl;

import com.alibaba.cloud.nacos.NacosDiscoveryProperties;
import com.alibaba.cloud.nacos.discovery.NacosServiceDiscovery;
import com.alibaba.nacos.api.exception.NacosException;
import io.zz.support.cloud.server.Server;
import io.zz.support.common.exception.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.cloud.client.ServiceInstance;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 基于 Nacos 注册中心的服务中心。
 * <p>
 * 从 Nacos 查询目标服务的健康实例，适合有注册中心的生产/测试环境。
 * 实例的完整地址默认按 scheme://ip:port 解析；如需显式指定访问地址，
 * 可在服务注册的 metadata 中携带 {@value #METADATA_URL} 键。
 * <p>
 * 说明：{@link NacosServiceDiscovery#getInstances(String)} 底层为 Nacos 客户端的
 * {@code selectInstances(..., subscribe=true)}，客户端自带本地订阅缓存，实例变更由服务端推送
 * 秒级生效、查询不产生网络往返，因此无需在本层再做额外缓存。
 */
@RequiredArgsConstructor
public class NacosServerCenter extends AbstractServerCenter {

    /**
     * 注册 metadata 中表示完整访问地址的键，优先级高于 ip:port 拼接
     */
    private static final String METADATA_URL = "url";

    private final NacosServiceDiscovery nacosServiceDiscovery;
    private final NacosDiscoveryProperties nacosDiscoveryProperties;

    @Override
    public Server getServer(String servername) {
        List<ServiceInstance> instances;
        try {
            instances = nacosServiceDiscovery.getInstances(servername);
        } catch (NacosException e) {
            throw ResultCode.NETWORK_FAILURE.toException("查询 Nacos 服务实例失败: " + servername, e);
        }
        if (instances == null || instances.isEmpty()) {
            return null;
        }
        return Server.builder()
                .namespace(nacosDiscoveryProperties.getNamespace())
                .servername(servername)
                .instances(instances.stream().map(this::toServerInstance).toList())
                .build();
    }

    private Server.Instance toServerInstance(ServiceInstance serviceInstance) {
        Map<String, String> rawMetadata = serviceInstance.getMetadata();
        Map<String, Object> metadata = new HashMap<>();
        if (rawMetadata != null) {
            metadata.putAll(rawMetadata);
        }
        return Server.Instance.builder()
                .url(rawMetadata == null ? null : rawMetadata.get(METADATA_URL))
                .schema(serviceInstance.isSecure() ? "https" : "http")
                .ip(serviceInstance.getHost())
                .port(serviceInstance.getPort())
                .meta(metadata)
                .build();
    }

    @Override
    public List<Server> listAll() {
        List<String> serviceNames;
        try {
            serviceNames = nacosServiceDiscovery.getServices();
        } catch (NacosException e) {
            throw ResultCode.NETWORK_FAILURE.toException("查询 Nacos 服务列表失败", e);
        }
        if (serviceNames == null || serviceNames.isEmpty()) {
            return List.of();
        }
        // 逐个服务取实例，过滤掉无可用实例的服务；getServer() 已统一处理异常
        return serviceNames.stream()
                .map(this::getServer)
                .filter(Objects::nonNull)
                .toList();
    }
}
