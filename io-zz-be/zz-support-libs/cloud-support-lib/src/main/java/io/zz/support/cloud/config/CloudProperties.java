package io.zz.support.cloud.config;

import io.zz.support.cloud.server.Server;
import io.zz.support.common.exception.ResultCode;
import lombok.*;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Data
@ConfigurationProperties(prefix = "io.zz.support.cloud")
public class CloudProperties {

    /**
     * 服务发现实现模式：nacos 从注册中心实时查询，local 读取本地静态配置 servers
     */
    private Mode mode = Mode.NACOS;

    /**
     * local 模式下的静态服务列表配置
     */
    private List<Server> servers;

    private Map<EndpointType, Endpoint> endpoints = Map.of(
            EndpointType.oplog, EndpointType.oplog.getDefaultEndpoint(),
            EndpointType.jobLog, EndpointType.jobLog.getDefaultEndpoint(),
            EndpointType.config, EndpointType.config.getDefaultEndpoint(),
            EndpointType.seqno, EndpointType.seqno.getDefaultEndpoint(),
            EndpointType.dtsTask, EndpointType.dtsTask.getDefaultEndpoint(),
            EndpointType.oss, EndpointType.oss.getDefaultEndpoint()
    );


    /**
     * 声明式客户端（{@code @HttpExchange}）相关配置，未配置时用默认值
     */
    private HttpExchangeProperties exchange = new HttpExchangeProperties();

    public enum Mode {
        NACOS,
        LOCAL
    }

    @Getter
    @AllArgsConstructor
    public enum EndpointType {
        oplog(Endpoint.builder()
                .enabled(true)
                .url("lb://infra-server/oplog/save-batch")
                .build()),
        jobLog(Endpoint.builder()
                .enabled(true)
                .url("lb://infra-server/job-log")
                .build()),
        config(Endpoint.builder()
                .enabled(true)
                .url("lb://infra-server/config/get-if-changed")
                .build()),
        seqno(Endpoint.builder()
                .enabled(true)
                .url("lb://infra-server/seqno/generate")
                .build()),
        permission(Endpoint.builder()
                .enabled(false)
                .url("lb://iam-server/permission/get")
                .build()),
        dtsTask(Endpoint.builder()
                .enabled(true)
                .url("lb://infra-server/dts-task/upsert")
                .build()),
        oss(Endpoint.builder()
                .enabled(true)
                .url("lb://infra-server/oss/byte/upload")
                .config(Map.of("bucket", ""))
                .build());
        private final Endpoint defaultEndpoint;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Endpoint {
        public static Endpoint EMPTY = Endpoint.builder().enabled(false).url(StringUtils.EMPTY).config(Map.of()).build();
        private Boolean enabled;
        private String url;
        private Map<String, Object> config;

        public Map<String, Object> getConfig() {
            return Optional.ofNullable(config).orElse(Map.of());
        }

        /**
         * 端点配置是否有效：servername 与 path 都非空才有效。
         * （注意语义：返回 true 表示配置可用，勿写成 isAnyBlank 那种“有空则 true”的反向判断）
         */
        public Boolean valid() {
            return StringUtils.isNoneBlank(url) && enabled;
        }

        public URI getUri() {
            try {
                return new URI(url);
            } catch (URISyntaxException e) {
                throw ResultCode.RUNTIME_EXCEPTION.toException("endpoint url: {} 错误", url, e);
            }
        }
    }


    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class HttpExchangeProperties {
        /**
         * 连接超时（毫秒）
         */
        private Long connectTimeout = TimeUnit.SECONDS.toMillis(3);

        /**
         * 响应超时（毫秒）。注意这是"从发起请求到收到响应头"的总时长上限，不是读 body 的超时；
         * 接口本身较慢（如首次触发数据源初始化）时调大这个值
         */
        private Long readTimeout = TimeUnit.SECONDS.toMillis(15);
    }
}
