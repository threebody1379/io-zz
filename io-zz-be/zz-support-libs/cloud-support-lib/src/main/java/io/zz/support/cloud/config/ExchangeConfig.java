package io.zz.support.cloud.config;

import io.zz.support.cloud.http.RequestHeaderInterceptor;
import io.zz.support.cloud.http.UnwrapperResponseInterceptor;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.exception.ResultCode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.client.loadbalancer.BlockingLoadBalancerInterceptor;
import org.springframework.cloud.client.loadbalancer.DeferringLoadBalancerInterceptor;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.client.support.RestClientHttpServiceGroupConfigurer;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

/**
 * 内部服务声明式客户端（{@code @HttpExchange}）的基础装配。
 * <ul>
 *     <li>{@link RestClient}：统一链路 Header + 服务名负载均衡拦截器（{@code lb://<服务名>}）
 *         + {@code ApiResp} 解包拦截器；</li>
 *     <li>{@link HttpServiceProxyFactory}：把 {@code @HttpExchange} 接口生成代理，
 *         各服务按需注册自己的客户端：{@code factory.createClient(EmailApi.class)}；</li>
 *     <li>{@code RestClientHttpServiceGroupConfigurer}：{@code @ImportHttpServices} 自动扫描注册的客户端
 *         也走同一套 RestClient 配置（否则 lb:// 无人解析、请求直接失败）。</li>
 * </ul>
 * 服务名解析：local 模式走 {@code LocalModeLoadBalancerClient}（本地静态 servers 配置），
 * nacos 模式走 Spring Cloud 的 {@code BlockingLoadBalancerClient}。
 */
@AutoConfiguration
@EnableConfigurationProperties(CloudProperties.class)
public class ExchangeConfig {

    @Bean
    public RestClient restClient(CloudProperties cloudProperties,
                                 ObjectProvider<AppRuntime> appRuntimeObjectProvider,
                                 ObjectProvider<LoadBalancerClient> loadBalancerClientProvider) {
        return builder(cloudProperties,
                appRuntimeObjectProvider.getIfAvailable(),
                loadBalancerClientProvider.getIfAvailable())
                .build();
    }

    /**
     * 统一 {@link HttpServiceProxyFactory}：把 {@code @HttpExchange} 接口生成代理。
     * <p>
     * 两种用法都收敛到上面的 RestClient 配置上：
     * <ul>
     *     <li>手动：{@code httpServiceProxyFactory.createClient(CaptchaApi.class)} 注册成 Bean；</li>
     *     <li>自动：{@code @ImportHttpServices}（见 {@link #restClientHttpServiceGroupConfigurer}）。</li>
     * </ul>
     */
    @Bean
    @ConditionalOnMissingBean
    public HttpServiceProxyFactory httpServiceProxyFactory(RestClient restClient) {
        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(restClient)).build();
    }

    /**
     * 让 {@code @ImportHttpServices} 自动注册的 {@code @HttpExchange} 客户端与 {@link #restClient(CloudProperties, ObjectProvider, ObjectProvider)}
     * 使用同一套配置。
     * <p>
     * Spring 为这些 HTTP Service 组复用的是容器里的 {@code RestClient.Builder} bean，它上面的拦截器
     * 与 {@link #restClient(CloudProperties, ObjectProvider, ObjectProvider)} 手工构造的 builder 并不一致：
     * 缺少 {@code ApiResp} 解包等配置，请求会直接失败。这里把组内的 client builder 按统一配置改写，
     * 两种注册方式行为一致（负载均衡拦截器只保留本类添加的那一个，见
     * {@link #isLoadBalancerInterceptor(ClientHttpRequestInterceptor)}）。
     */
    @Bean
    public RestClientHttpServiceGroupConfigurer restClientHttpServiceGroupConfigurer(
            CloudProperties cloudProperties,
            ObjectProvider<AppRuntime> appRuntimeObjectProvider,
            ObjectProvider<LoadBalancerClient> loadBalancerClientProvider) {
        AppRuntime appRuntime = appRuntimeObjectProvider.getIfAvailable();
        LoadBalancerClient loadBalancerClient = loadBalancerClientProvider.getIfAvailable();
        return groups -> groups.forEachClient((group, clientBuilder) ->
                configure(clientBuilder, cloudProperties, appRuntime, loadBalancerClient));
    }

    private RestClient.Builder builder(CloudProperties cloudProperties,
                                       AppRuntime appRuntime,
                                       LoadBalancerClient loadBalancerClient) {
        RestClient.Builder restClientBuilder = RestClient.builder();
        configure(restClientBuilder, cloudProperties, appRuntime, loadBalancerClient);
        return restClientBuilder;
    }

    private void configure(RestClient.Builder restClientBuilder,
                           CloudProperties cloudProperties,
                           AppRuntime appRuntime,
                           LoadBalancerClient loadBalancerClient) {
        // 没有 LoadBalancerClient（未启用服务发现）时不加拦截器，lb:// 这类地址会直接失败并给出明确报错
        List<ClientHttpRequestInterceptor> interceptors = loadBalancerClient == null
                ? List.of()
                : List.of(new LoadBalancerInterceptor(loadBalancerClient));
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(cloudProperties.getExchange().getConnectTimeout()))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(cloudProperties.getExchange().getReadTimeout()));
        restClientBuilder
                .requestInterceptors(clientHttpRequestInterceptors -> {
                    // 先摘掉 Spring Cloud 自动装上的那个负载均衡拦截器，只保留本类添加的（两者委托的
                    // LoadBalancerClient 相同，叠加会让地址被解析两次）
                    clientHttpRequestInterceptors.removeIf(ExchangeConfig::isLoadBalancerInterceptor);
                    clientHttpRequestInterceptors.addAll(interceptors);
                    clientHttpRequestInterceptors.add(new RequestHeaderInterceptor(appRuntime));
                    // 放最后：先拿到原始响应解包，再往外返回
                    clientHttpRequestInterceptors.add(new UnwrapperResponseInterceptor());
                })
                .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
                    throw ResultCode.NETWORK_FAILURE.toException("请求失败", response.getStatusCode());
                })
                .requestFactory(requestFactory);
    }

    /**
     * 是否负载均衡拦截器：本类添加的 {@link LoadBalancerInterceptor}，或 Spring Cloud 的
     * {@code LoadBalancerRestClientBuilderBeanPostProcessor} 自动装到 {@code RestClient.Builder} bean
     * 上的 {@code DeferringLoadBalancerInterceptor}（其内部委托的 {@code BlockingLoadBalancerInterceptor}
     * 默认实现就是 {@link LoadBalancerInterceptor}）。
     * <p>
     * 之所以要去重：两个拦截器都会把 {@code lb://<服务名>} 解析成实例地址。第一个解析完把 URI 改写成
     * {@code http://127.0.0.1:8094/...}，第二个再执行时从 URI 上取到的 {@code host} 已是 {@code 127.0.0.1}，
     * 于是拿它当服务名去查，抛 {@code BusinessException}「未发现服务: 127.0.0.1」。
     */
    private static boolean isLoadBalancerInterceptor(ClientHttpRequestInterceptor interceptor) {
        return interceptor instanceof BlockingLoadBalancerInterceptor
                || interceptor instanceof DeferringLoadBalancerInterceptor;
    }
}
