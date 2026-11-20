package io.zz.support.cloud.config;

import com.alibaba.cloud.nacos.NacosDiscoveryProperties;
import com.alibaba.cloud.nacos.discovery.NacosServiceDiscovery;
import io.zz.support.cloud.clients.impl.*;
import io.zz.support.cloud.http.LocalModeLoadBalancerClient;
import io.zz.support.cloud.server.ServerCenter;
import io.zz.support.cloud.server.impl.LocalServerCenter;
import io.zz.support.cloud.server.impl.NacosServerCenter;
import io.zz.support.common.cloud.*;
import io.zz.support.common.cloud.vo.ConfigDict;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.exception.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/**
 * cloud-support-lib 自动装配入口。
 * <p>
 * 按配置 {@code io.zz.support.cloud.mode} 注册对应的 {@link ServerCenter} 实现：
 * <ul>
 *     <li>nacos（默认，见 {@link NacosServerCenterConfig}）：从 Nacos 注册中心查询，需要实际服务自行引入
 *         {@code spring-cloud-starter-alibaba-nacos-discovery}（本库为 provided，不会传递）并启用 discovery</li>
 *     <li>local：{@link LocalServerCenter}，读取 {@code io.zz.support.cloud.servers} 静态配置，无需任何注册中心依赖</li>
 * </ul>
 * 应用内可自定义 {@link ServerCenter} Bean 覆盖默认装配。
 * <p>
 * 注意：nacos 相关装配被隔离在 {@link NacosServerCenterConfig}，只有当类路径上存在 nacos discovery 时才生效。
 * 因此仅用 local 模式、且未引入 nacos 依赖的服务不会因为加载不到 Nacos 类而启动失败。
 */
@Slf4j
@AutoConfiguration
@EnableConfigurationProperties(CloudProperties.class)
public class CloudConfig {
    @Bean
    @ConditionalOnMissingBean(ServerCenter.class)
    @ConditionalOnProperty(prefix = "io.zz.support.cloud", name = "mode", havingValue = "local")
    LocalServerCenter localServerCenter(CloudProperties cloudProperties) {
        return new LocalServerCenter(cloudProperties);
    }

    /**
     * local 模式的负载均衡客户端：把 {@code lb://<服务名>} 解析到本地静态配置的地址。
     * <p>
     * 标记 {@code @Primary}：classpath 上有 spring-cloud-loadbalancer 时，Spring Cloud 会另外注册
     * {@code BlockingLoadBalancerClient}（它依赖注册中心），本地模式必须优先用本实现。
     */
    @Bean
    @Primary
    @ConditionalOnProperty(prefix = "io.zz.support.cloud", name = "mode", havingValue = "local")
    LocalModeLoadBalancerClient localModeLoadBalancerClient(ObjectProvider<ServerCenter> serverCenterProvider) {
        return new LocalModeLoadBalancerClient(serverCenterProvider.getIfAvailable());
    }


    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(ServerCenter.class)
    @ConditionalOnProperty(prefix = "io.zz.support.cloud", name = "mode", havingValue = "nacos", matchIfMissing = true)
    @ConditionalOnClass(name = "com.alibaba.cloud.nacos.discovery.NacosServiceDiscovery")
    static class NacosServerCenterConfig {

        @Bean
        NacosServerCenter nacosServerCenter(NacosServiceDiscovery nacosServiceDiscovery,
                                            NacosDiscoveryProperties nacosDiscoveryProperties) {
            return new NacosServerCenter(nacosServiceDiscovery, nacosDiscoveryProperties);
        }
    }

    @Bean(destroyMethod = "shutdownNow")
    @ConditionalOnMissingBean(name = {"io-zz-support-cloud-scheduled-thread"})
    ScheduledThreadPoolExecutor cloudScheduledExecutor() {
        return new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "io-zz-support-cloud-scheduled-thread");
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * 操作日志批量上报装配。
     * <p>
     * 这里不按 ServerCenter 做条件装配：ServerCenter 缺失（如未配置 mode/servers、也未引入 nacos 依赖）时
     * 仍然注册 OplogClient，由实现内部降级为"不上报 + 明确告警"，调用方注入不会空指针、问题可见。
     */
    @Configuration(proxyBeanMethods = false)
    static class ClientsConfig {

        @Bean
        @ConditionalOnMissingBean(OplogClient.class)
        @ConditionalOnProperty(prefix = "io.zz.support.endpoints.oplog", name = "enabled", havingValue = "true", matchIfMissing = true)
        OplogClient oplogClient(RestClient restClient,
                                CloudProperties cloudProperties,
                                ScheduledThreadPoolExecutor cloudScheduledExecutor) {
            CloudProperties.Endpoint endpoint = cloudProperties.getEndpoints()
                    .getOrDefault(CloudProperties.EndpointType.oplog, CloudProperties.EndpointType.oplog.getDefaultEndpoint());
            if (!endpoint.valid()) {
                return _ -> {

                };
            }
            URI uri = endpoint.getUri();
            return OplogClientImpl.builder()
                    .endpoint(endpoint)
                    .executor(cloudScheduledExecutor)
                    .consumer(logs ->
                            restClient.post().uri(uri)
                                    .body(Map.of("logs", logs))
                                    .retrieve()
                                    .body(Void.class))
                    .build();
        }

        @Bean
        @ConditionalOnMissingBean(JobLogClient.class)
        @ConditionalOnProperty(prefix = "io.zz.support.endpoints.jobLog", name = "enabled", havingValue = "true", matchIfMissing = true)
        JobLogClient jobLogClient(RestClient restClient,
                                  CloudProperties cloudProperties,
                                  ScheduledThreadPoolExecutor cloudScheduledExecutor) {
            CloudProperties.Endpoint endpoint = cloudProperties.getEndpoints()
                    .getOrDefault(CloudProperties.EndpointType.jobLog, CloudProperties.EndpointType.jobLog.getDefaultEndpoint());
            if (!endpoint.valid()) {
                return new JobLogClient() {
                    @Override
                    public void report(JobLogVO jobLog) {

                    }

                    @Override
                    public GetPreviousContextResp getPreviousContext(String req) {
                        return GetPreviousContextResp.EMPTY;
                    }
                };
            }
            URI uri = endpoint.getUri();
            return JobLogClientImpl.builder()
                    .endpoint(endpoint)
                    .executor(cloudScheduledExecutor)
                    .jobLogFunction(new JobLogClient.JobLogFunction() {
                        @Override
                        public void consume(List<JobLogVO> logs) {
                            String savePath = (String) endpoint.getConfig().getOrDefault("savePath", "/save-batch");
                            restClient.post().uri(uri + savePath)
                                    .body(Map.of("logs", logs))
                                    .retrieve()
                                    .body(Void.class);

                        }

                        @Override
                        public JobLogClient.GetPreviousContextResp getPreviousContext(String handler) {
                            String previousContext = (String) endpoint.getConfig().getOrDefault("previousContext", "/get-previous-context");
                            return restClient.post().uri(uri + previousContext)
                                    .body(Map.of("handler", handler))
                                    .retrieve()
                                    .body(JobLogClient.GetPreviousContextResp.class);
                        }
                    })
                    .build();
        }

        @Bean
        @ConditionalOnMissingBean(ConfigClient.class)
        @ConditionalOnProperty(prefix = "io.zz.support.endpoints.config", name = "enabled", havingValue = "true", matchIfMissing = true)
        ConfigClient configClient(RestClient restClient,
                                  CloudProperties cloudProperties,
                                  ScheduledThreadPoolExecutor cloudScheduledExecutor) {
            CloudProperties.Endpoint endpoint = cloudProperties.getEndpoints()
                    .getOrDefault(CloudProperties.EndpointType.config, CloudProperties.EndpointType.config.getDefaultEndpoint());
            if (!endpoint.valid()) {
                return new ConfigClient() {
                    @Override
                    public <T> T getConfig(String code, Class<T> t, T defaultValue) {
                        return defaultValue;
                    }
                };
            }
            URI uri = endpoint.getUri();
            return ConfigClientImpl.builder()
                    .endpoint(endpoint)
                    .executor(cloudScheduledExecutor)
                    .supplier(integer -> restClient.post().uri(uri)
                            .body(Map.of("watermark", integer))
                            .retrieve()
                            .body(ConfigDict.class))
                    .build();

        }

        /**
         * 发号器客户端：一次批量取号（默认 20 个）缓存到本地，业务取号只读本地缓存，
         * 低于低水位时由 cloudScheduledExecutor 后台补充。
         */
        @Bean
        @ConditionalOnMissingBean(SeqnoClient.class)
        @ConditionalOnProperty(prefix = "io.zz.support.endpoints.seqno", name = "enabled", havingValue = "true", matchIfMissing = true)
        SeqnoClient seqnoClient(RestClient restClient,
                                CloudProperties cloudProperties,
                                ScheduledThreadPoolExecutor cloudScheduledExecutor) {
            CloudProperties.Endpoint endpoint = cloudProperties.getEndpoints()
                    .getOrDefault(CloudProperties.EndpointType.seqno, CloudProperties.EndpointType.seqno.getDefaultEndpoint());
            if (!endpoint.valid()) {
                // 发号不可用不能返回伪造编码，调用时明确失败
                return (sceneCode, params) -> {
                    throw ResultCode.NETWORK_FAILURE.toException("seqno 端点未启用, sceneCode: {}", sceneCode);
                };
            }
            URI uri = endpoint.getUri();
            SeqnoClient.BatchSupplier supplier = (sceneCode, count, params) -> {
                Map<String, Object> body = new HashMap<>(4);
                body.put("sceneCode", sceneCode);
                body.put("count", count);
                body.put("params", params);
                return restClient.post().uri(uri)
                        .body(body)
                        .retrieve()
                        .body(SeqnoClient.GenerateResp.class);
            };
            return SeqnoClientImpl.builder()
                    .endpoint(endpoint)
                    .executor(cloudScheduledExecutor)
                    .supplier(supplier)
                    .build();
        }

        @Bean
        @ConditionalOnMissingBean(PermissionClient.class)
        @ConditionalOnProperty(prefix = "io.zz.support.endpoints.permission", name = "enabled", havingValue = "true", matchIfMissing = false)
        PermissionClient permissionClient(RestClient restClient,
                                          CloudProperties cloudProperties) {
            CloudProperties.Endpoint endpoint = cloudProperties.getEndpoints()
                    .getOrDefault(CloudProperties.EndpointType.permission, CloudProperties.EndpointType.permission.getDefaultEndpoint());
            if (!endpoint.valid()) {
                return _ -> PermissionClient.PermissionVO.EMPTY;
            }
            URI uri = endpoint.getUri();
            return PermissionClientImpl.builder()
                    .supplier(integer -> restClient.post().uri(uri)
                            .body(Map.of("accountId", integer))
                            .retrieve()
                            .body(PermissionClient.PermissionVO.class))
                    .build();

        }

        @Bean
        @ConditionalOnMissingBean(DtsTaskClient.class)
        @ConditionalOnProperty(prefix = "io.zz.support.endpoints.dtsTask", name = "enabled", havingValue = "true", matchIfMissing = true)
        DtsTaskClient dtsTaskClient(RestClient restClient,
                                    CloudProperties cloudProperties) {
            CloudProperties.Endpoint endpoint = cloudProperties.getEndpoints()
                    .getOrDefault(CloudProperties.EndpointType.dtsTask, CloudProperties.EndpointType.dtsTask.getDefaultEndpoint());
            if (!endpoint.valid()) {
                return new DtsTaskClient() {
                    @Override
                    public Long submit(DtsTaskClient.SubmitReq req) {
                        return null;
                    }

                    @Override
                    public void success(DtsTaskClient.SuccessReq req) {
                    }

                    @Override
                    public void fail(DtsTaskClient.FailReq req) {
                    }
                };
            }
            URI uri = endpoint.getUri();
            DtsTaskClient.DtsTaskConsumer consumer = req -> {
                Map<String, Object> body = new HashMap<>(16);
                body.put("id", req.getId());
                body.put("scene", req.getScene());
                body.put("type", req.getType() == null ? null : req.getType().name());
                body.put("status", req.getStatus() == null ? null : req.getStatus().name());
                body.put("filename", req.getFilename());
                body.put("url", req.getUrl());
                body.put("failMsg", req.getFailMsg());
                body.put("rowCount", req.getRowCount());
                body.put("endTime", req.getEndTime());
                try {
                    return restClient.post().uri(uri).body(body).retrieve().body(Long.class);
                } catch (Exception e) {
                    log.warn("DtsTaskClient 上报失败: {}", req, e);
                    return null;
                }
            };
            return new DtsTaskClientImpl(consumer);
        }

        @Bean
        @ConditionalOnMissingBean(OssClient.class)
        @ConditionalOnProperty(prefix = "io.zz.support.endpoints.oss", name = "enabled", havingValue = "true", matchIfMissing = true)
        OssClient ossClient(RestClient restClient,
                            CloudProperties cloudProperties) {
            CloudProperties.Endpoint endpoint = cloudProperties.getEndpoints()
                    .getOrDefault(CloudProperties.EndpointType.oss, CloudProperties.EndpointType.oss.getDefaultEndpoint());
            if (!endpoint.valid()) {
                return new OssClient() {
                    @Override
                    public OssClient.UploadResp putByteObject(OssClient.UploadStreamReq req) {
                        return null;
                    }
                };
            }
            URI uri = endpoint.getUri();
            OssClient.OssConsumer consumer = req -> {
                if (req.getBytes() == null) {
                    throw new IllegalArgumentException("文件字节不能为空");
                }
                // bucket 由 CloudProperties 配置（默认空，服务端按默认策略选桶）；needPreviewUrl 固定 false；providerType 不传
                String bucket = Objects.toString(endpoint.getConfig().get("bucket"), "");
                OssClient.UploadBody body = OssClient.UploadBody.builder()
                        .bytes(req.getBytes())
                        .fileName(req.getFileName())
                        .contentType(req.getContentType())
                        .fileSize(req.getFileSize() != null ? req.getFileSize() : (long) req.getBytes().length)
                        .bucketAlias(bucket)
                        .needPreviewUrl(false)
                        .bizType(req.getBizType())
                        .bizNo(req.getBizNo())
                        .build();
                return restClient.post().uri(uri)
                        .body(body)
                        .retrieve()
                        .body(OssClient.UploadResp.class);

            };
            return new OssClientImpl(consumer);
        }
    }
}
