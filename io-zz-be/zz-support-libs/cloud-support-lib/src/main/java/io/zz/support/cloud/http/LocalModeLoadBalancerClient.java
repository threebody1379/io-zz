package io.zz.support.cloud.http;

import io.zz.support.cloud.server.ServerCenter;
import io.zz.support.common.exception.ResultCode;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.cloud.client.DefaultServiceInstance;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerRequest;
import org.springframework.cloud.client.loadbalancer.Request;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.URI;
import java.util.Map;

/**
 * local 模式（{@code io.zz.support.cloud.mode=local}）下的 {@link LoadBalancerClient}。
 * <p>
 * 与 nacos 模式下 Spring Cloud 自带的 {@code BlockingLoadBalancerClient} 对等：
 * 实例信息不来自注册中心，而是由 {@link ServerCenter}（{@code LocalServerCenter}）
 * 读取本地静态配置 {@code io.zz.support.cloud.servers}。
 * 因此 {@code @HttpExchange("lb://infra-server/email")} 里的服务名能被解析成
 * {@code http://127.0.0.1:8092} 这类本地地址。
 * <p>
 * 切到 nacos 时把 mode 改成 NACOS 即可：本实现不再注册，由 Spring Cloud 的
 * {@code BlockingLoadBalancerClient} 接管，契约里的 {@code lb://<服务名>} 保持不变。
 */
@RequiredArgsConstructor
public class LocalModeLoadBalancerClient implements LoadBalancerClient {

    private static final String LB_SCHEME = "lb";
    private static final String HTTP_SCHEME = "http";
    private static final String HTTPS_SCHEME = "https";

    private final ServerCenter serverCenter;

    @Override
    public <T> T execute(String serviceId, LoadBalancerRequest<T> request) throws IOException {
        return execute(serviceId, choose(serviceId), request);
    }

    @Override
    public <T> T execute(String serviceId, ServiceInstance serviceInstance, LoadBalancerRequest<T> request) throws IOException {
        try {
            return request.apply(serviceInstance);
        } catch (IOException | RuntimeException e) {
            // IO 异常交给上层（RestClient 会包装），业务异常（如远端 ApiResp 错误码）原样抛出，不要吞掉
            throw e;
        } catch (Exception e) {
            throw ResultCode.NETWORK_FAILURE.toException("调用服务失败: " + serviceId, e);
        }
    }

    /**
     * 按服务名选一个实例。{@link ServerCenter#getServerUrl(String)} 内部按服务维度做轮询。
     */
    @Override
    public ServiceInstance choose(String serviceId) {
        if (serverCenter == null) {
            throw ResultCode.ENTITY_NOT_FOUND.toException("未启用服务发现, 无法解析服务: " + serviceId);
        }
        if (serverCenter.getServer(serviceId) == null) {
            throw ResultCode.ENTITY_NOT_FOUND.toException("未发现服务: " + serviceId);
        }
        String url = serverCenter.getServerUrl(serviceId);
        if (StringUtils.isBlank(url)) {
            throw ResultCode.ENTITY_NOT_FOUND.toException("服务无可用实例: " + serviceId);
        }
        URI uri = URI.create(url);
        DefaultServiceInstance instance = new DefaultServiceInstance(url, serviceId, uri.getHost(), uri.getPort(),
                HTTPS_SCHEME.equals(uri.getScheme()), Map.of());
        // 保留完整地址（实例地址可能带上下文路径）
        instance.setUri(uri);
        return instance;
    }

    @Override
    public <T> ServiceInstance choose(String serviceId, Request<T> request) {
        return choose(serviceId);
    }

    /**
     * 把 {@code lb://<服务名>/path} 还原成实际实例地址，保留原始 path 与 query。
     */
    @Override
    public URI reconstructURI(ServiceInstance instance, URI original) {
        String scheme = original.getScheme();
        if (StringUtils.isBlank(scheme) || LB_SCHEME.equals(scheme)) {
            scheme = instance.isSecure() ? HTTPS_SCHEME : HTTP_SCHEME;
        }
        UriComponentsBuilder builder = UriComponentsBuilder.fromUri(original)
                .scheme(scheme)
                .host(instance.getHost())
                .port(instance.getPort());
        String contextPath = instance.getUri() == null ? null : instance.getUri().getPath();
        if (StringUtils.isNotBlank(contextPath)) {
            builder.replacePath(StringUtils.removeEnd(contextPath, "/") + StringUtils.defaultString(original.getPath()));
        }
        return URI.create(builder.build(true).toUriString());
    }
}
