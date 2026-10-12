package io.zz.gateway.config;

import io.zz.support.common.context.AppRuntime;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GatewayProperties.class)
public class GatewayConfig {

    /**
     * 应用运行信息：servername 会作为 Zz-Servername 下发给下游，供下游 oplog / jobLog 记录调用来源；
     * serverCode 用于统一响应体的错误码前缀拼接。
     */
    @Bean
    @ConditionalOnMissingBean
    AppRuntime appRuntime(ApplicationContext applicationContext) {
        Environment environment = applicationContext.getEnvironment();
        return AppRuntime.builder()
                .servername(environment.getProperty(AppRuntime.ENV_KEY_SERVER_NAME, ""))
                .serverCode(environment.getProperty(AppRuntime.ENV_KEY_SERVER_CODE, "999"))
                .serverVersion(environment.getProperty(AppRuntime.ENV_KEY_SERVER_VERSION, "1.0.0"))
                .serverDescription(environment.getProperty(AppRuntime.ENV_KEY_SERVER_DESCRIPTION, ""))
                .serverPort(environment.getProperty(AppRuntime.ENV_KEY_SERVER_PORT, Integer.class))
                .profiles(environment.getActiveProfiles())
                .build();
    }
}
