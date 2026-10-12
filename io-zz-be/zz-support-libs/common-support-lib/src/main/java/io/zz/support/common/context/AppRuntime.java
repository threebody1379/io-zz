package io.zz.support.common.context;

import com.google.common.base.Enums;
import com.google.common.base.Joiner;
import io.zz.support.common.enums.AppEnvEnum;
import io.zz.support.common.utils.IpUtils;
import io.zz.support.common.utils.UUIDBuilder;
import lombok.Builder;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.time.LocalDateTime;
import java.util.Arrays;

@Slf4j
@Data
public class AppRuntime {

    /**
     * 当前进程内的运行实例，实例化时自动注册。
     * 无需注入依赖。
     */
    private static volatile AppRuntime INSTANCE = null;

    public static final String ENV_KEY_SERVER_NAME = "spring.application.name";
    public static final String ENV_KEY_SERVER_CODE = "spring.application.code";
    public static final String ENV_KEY_SERVER_VERSION = "spring.application.version";
    public static final String ENV_KEY_SERVER_DESCRIPTION = "spring.application.description";
    public static final String ENV_KEY_SERVER_PORT = "server.port";

    String servername;
    String serverCode;
    String serverVersion;
    String serverDescription;
    Integer serverPort;
    String instanceId;
    AppEnvEnum env;

    LocalDateTime startTime;
    String hostIP;

    @Builder
    public AppRuntime(String servername,
                      String serverCode,
                      String serverVersion,
                      String serverDescription,
                      Integer serverPort,
                      String[] profiles) {
        this.servername = servername;
        this.serverCode = serverCode;
        this.serverVersion = serverVersion;
        this.serverDescription = serverDescription;
        this.instanceId = UUIDBuilder.generateShortUuid();
        this.env = Arrays.stream(profiles)
                .filter(e -> Enums.getIfPresent(AppEnvEnum.class, e).isPresent())
                .findFirst().map(AppEnvEnum::valueOf).orElse(AppEnvEnum.unknown);
        this.startTime = LocalDateTime.now();
        try {
            this.hostIP = IpUtils.getLocalIpAddress();
        } catch (Exception e) {
            log.error("failed to get host ip", e);
        }
        this.serverPort = serverPort;
        // 构造即注册，供外部静态引用（容器创建、测试手动 new 均生效）
        AppRuntime.INSTANCE = this;
    }

    /**
     * 构建一个带服务名+环境+参数的key
     */
    public String buildPrefixKey(Object... keys) {
        StringBuilder sb = new StringBuilder(StringUtils.firstNonBlank(getServername(), getServerCode())).append(":");
        if (getEnv() != AppEnvEnum.prod) {
            sb.append(getEnv().name()).append(":");
        }
        sb.append(Joiner.on(":").skipNulls().join(keys));
        return sb.toString();
    }

    /**
     * 获取当前运行实例；应用尚未初始化（非 Spring 环境）时为 null。
     */
    public static AppRuntime getInstance() {
        return INSTANCE;
    }
}
