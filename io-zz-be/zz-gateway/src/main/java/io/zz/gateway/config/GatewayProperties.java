package io.zz.gateway.config;

import io.jsonwebtoken.security.Keys;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.boot.context.properties.ConfigurationProperties;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 网关配置，对应 {@code io.zz.support.gateway} 前缀。
 */
@Data
@ConfigurationProperties(prefix = "io.zz.support.gateway")
public class GatewayProperties {

    private GatewayAuthProperties auth = new GatewayAuthProperties();

    private Sentinel sentinel = new Sentinel();

    /**
     * 网关鉴权配置，对应 {@code io.zz.support.gateway.auth} 前缀。
     * <p>
     * 密钥必须与业务服务的 {@code io.zz.support.web.context.secret} 保持一致，否则网关解不开 iam 签发的令牌。
     * {@code ignoreAuthPaths} 是「匿名可访问」的外部路径（含服务前缀），等价于各业务服务上 {@code @IgnoreAuth}
     * 里对外暴露的那部分；业务服务内的服务间契约（/oplog、/job-log、/config 等）走 {@code lb://} 直连不经过网关，
     * 因此不需要在此放行。
     */
    @Data
    public static class GatewayAuthProperties {

        /**
         * 匿名路径默认值：登录相关接口 + 各服务 API 文档 + 网关自身 actuator。
         * 注意列表属性被外部配置覆盖时不合并，调整时需要在 yaml 里写全量。
         */
        private static final List<String> DEFAULT_IGNORE_AUTH_PATHS = List.of(
                // iam LoginController：/auth 下全部接口均标注 @IgnoreAuth（登录、验证码、刷新令牌）
                "/iam/auth/**",
                // API 文档
                "/infra/swagger-ui/**",
                "/infra/swagger-ui.html",
                "/infra/v3/api-docs/**",
                "/infra/v3/api-docs",
                "/infra/doc.html",
                "/infra/webjars/**",
                "/iam/swagger-ui/**",
                "/iam/swagger-ui.html",
                "/iam/v3/api-docs/**",
                "/iam/v3/api-docs",
                "/iam/doc.html",
                "/iam/webjars/**",
                // 网关自身：健康检查、路由查看
                "/actuator/**",
                // 报表对外分享：免登录公开预览/执行（令牌自包含参数，preview 时解码校验）
                "/report/share/public/**");

        /**
         * JWT 密钥，默认值与 WebProperties.ContextProperties#secret 相同
         */
        private String secret = "io-zz-web-jwt-secret-key-copyright-at-zengxiaobo";

        private List<String> ignoreAuthPaths = DEFAULT_IGNORE_AUTH_PATHS;

        /**
         * 每次解析即时构造：Keys.hmacShaKeyFor 只是包装字节数组，开销可忽略，不做缓存可避免密钥刷新后不生效
         */
        public SecretKey buildSecretKey() {
            return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        }
    }

    /**
     * Sentinel 限流 / 熔断配置。
     * <p>
     * 规则优先来自 Nacos 数据源（{@code spring.cloud.sentinel.datasource.*}）；这里的内置规则只在对应资源
     * 尚无任何规则时加载，用于 Nacos 不可用或未配置规则时的兜底，避免网关"装了 Sentinel 但没有阈值"。
     */
    @Data
    public static class Sentinel {

        /**
         * 是否加载内置兜底规则
         */
        private boolean defaultRulesEnabled = true;

        /**
         * 兜底限流规则，resource 取 routeId（与路由定义中的 id 一致）。
         * 用可变列表：List.of() 得到的不可变列表无法被 Spring Boot 按索引覆盖（如 flow[0].qps=1）。
         */
        private List<FlowRule> flow = List.of();

        /**
         * 兜底熔断规则（慢调用比例模式）
         */
        private List<DegradeRule> degrade = List.of();

        /**
         * 规则的 Nacos 数据源，可用时以其下发的规则为准，推送即生效
         */
        private Datasource datasource = new Datasource();
    }

    /**
     * 网关流控规则（对应 Sentinel 的 GatewayFlowRule）
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FlowRule {

        /**
         * routeId，或自定义 API 分组名
         */
        private String resource;

        /**
         * 该资源每秒允许通过的请求数
         */
        private int qps = 200;

        /**
         * 单个客户端 IP 每秒允许的请求数，小于等于 0 表示不按 IP 限流
         */
        private int clientIpQps = 50;

        /**
         * 统计窗口（秒）
         */
        private int intervalSec = 1;
    }

    /**
     * 熔断降级规则（对应 Sentinel 的 DegradeRule，固定走慢调用比例策略）
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DegradeRule {

        /**
         * routeId，资源名需与流控规则一致
         */
        private String resource;

        /**
         * 慢调用临界 RT（毫秒），响应时间超过它即记为慢调用
         */
        private int slowRatioThreshold = 2000;

        /**
         * 慢调用比例阈值（0~1），超过该比例触发熔断
         */
        private double slowRatio = 0.5;

        /**
         * 触发熔断所需的最小请求数，低于该值不熔断，避免样本太少误判
         */
        private int minRequestAmount = 10;

        /**
         * 统计时长（秒）
         */
        private int statIntervalSec = 10;

        /**
         * 熔断持续时间（秒），期间请求直接被拒
         */
        private int timeWindow = 30;
    }

    /**
     * Sentinel 规则的 Nacos 数据源。
     * <p>
     * 没有复用 {@code spring.cloud.sentinel.datasource.*}：那套配置由
     * {@code spring-cloud-starter-alibaba-sentinel} 处理，而该 starter 会传递
     * {@code sentinel-spring-webmvc-v6x-adapter}，与 WebFlux 网关冲突（MvcFoundOnClasspathException）。
     */
    @Data
    public static class Datasource {

        /**
         * 关闭后只使用内置兜底规则
         */
        private boolean enabled = true;

        /**
         * Nacos 地址，形如 127.0.0.1:8848
         */
        private String serverAddr = "127.0.0.1:8848";

        private String username = "nacos";

        private String password = "nacos";

        /**
         * 命名空间，留空表示 public
         */
        private String namespace = "";

        private String groupId = "SENTINEL_GROUP";

        /**
         * 网关流控规则（GatewayFlowRule 数组）的 dataId
         */
        private String flowDataId = "zz-gateway-gw-flow";

        /**
         * 熔断规则（DegradeRule 数组）的 dataId
         */
        private String degradeDataId = "zz-gateway-degrade";
    }
}
