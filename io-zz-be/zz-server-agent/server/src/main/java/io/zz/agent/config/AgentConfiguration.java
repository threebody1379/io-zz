package io.zz.agent.config;

import io.agentscope.runtime.sandbox.manager.ManagerConfig;
import io.agentscope.runtime.sandbox.manager.SandboxService;
import io.agentscope.runtime.sandbox.manager.client.container.docker.DockerClientStarter;
import io.agentscope.runtime.sandbox.manager.model.container.PortRange;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * agent 域装配入口：外层只做聚合，各子域配置以静态内部类的形式挂在下面。
 */
@Configuration
public class AgentConfiguration {

    /**
     * 沙箱服务装配。
     * <p>
     * {@link SandboxService} 是管理沙箱容器的<b>进程级单例</b>：负责按 (账号ID（框架字段仍名 userId）, sessionId, sandboxType) 创建/复用/回收容器，
     * 具体某个沙箱（如 {@code BaseSandbox}）只是它的轻量句柄，工具调用时才真正创建容器。
     * <p>
     * 由 {@code io.zz.agent.sandbox.enabled=false} 关闭，关闭后依赖沙箱的工具不再下发。
     */
    @Slf4j
    @Configuration
    @RequiredArgsConstructor
    @ConditionalOnProperty(prefix = AgentProperties.PREFIX,
            name = "sandbox.enabled", havingValue = "true", matchIfMissing = true)
    public static class SandboxConfiguration {

        private final AgentProperties properties;

        /**
         * 沙箱服务：容器在首次工具调用时惰性创建，因此这里启动不依赖 Docker 可用；
         * 应用关闭时 {@code close()} 会清理进程内登记的所有容器。
         */
        @Bean(destroyMethod = "close")
        public SandboxService sandboxService() {
            AgentProperties.Sandbox sandbox = properties.getSandbox();
            ManagerConfig.Builder builder = ManagerConfig.builder()
                    .containerPrefixKey(sandbox.getContainerPrefix())
                    .portRange(new PortRange(sandbox.getPortRangeStart(), sandbox.getPortRangeEnd()))
                    .clientStarter(DockerClientStarter.builder()
                            .host(sandbox.getDockerHost())
                            .port(sandbox.getDockerPort())
                            .build());

            if (StringUtils.isNotBlank(sandbox.getBaseUrl())) {
                builder.baseUrl(sandbox.getBaseUrl()).bearerToken(sandbox.getBearerToken());
                log.info("沙箱服务启动模式: 远端 {}", sandbox.getBaseUrl());
            }
            else {
                log.info("沙箱服务启动模式: 本地 Docker {}:{}", sandbox.getDockerHost(), sandbox.getDockerPort());
            }

            SandboxService sandboxService = new SandboxService(builder.build());
            // start() 内部连接失败只记录日志，不会中断应用启动
            sandboxService.start();
            return sandboxService;
        }
    }
}
