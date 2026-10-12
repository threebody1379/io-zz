package io.zz.support.web.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.zz.support.common.context.AppRuntime;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.util.Set;

/**
 * open-api 文档公共配置。
 * <p>
 * 各服务引入 springdoc 依赖后, 基础文档能力无需额外配置:
 * <ul>
 *   <li>OpenAPI 标题/版本/描述: 默认来自 AppRuntime(spring.application.*), 可通过
 *       yml 的 io.zz.support.web.open-api.title / version / description 覆盖;</li>
 *   <li>通过 io.zz.support.web.open-api.enabled=false 关闭本公共配置(可选);</li>
 *   <li>文档排除路径: 默认排除 /error, 可用 io.zz.support.web.open-api.paths-to-exclude 自定义;</li>
 *   <li>文档分组: 用 springdoc 原生配置 springdoc.group-configs 声明即可(springdoc 启动
 *       时会把 group-configs 转为 GroupedOpenApi 并在 UI 显示分组), 本配置不参与分组注册。</li>
 * </ul>
 */
@AutoConfiguration(after = {WebConfig.class})
@EnableConfigurationProperties(WebProperties.class)
@ConditionalOnProperty(prefix = "io.zz.support.web.open-api", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnClass(name = "org.springdoc.core.events.SpringDocAppInitializer")
@RequiredArgsConstructor
public class OpenApiConfig {

    private final WebProperties webProperties;

    @Bean
    @ConditionalOnMissingBean
    public OpenAPI openAPI(AppRuntime appRuntime) {
        return new OpenAPI()
                .info(new Info()
                        .title(appRuntime.getServername())
                        .version(appRuntime.getServerVersion())
                        .description(appRuntime.getServerDescription()));
    }

    /**
     * 从最终文档中移除排除路径(如 Spring Boot 的 /error), 保证对外文档纯净。
     */
    @Bean
    public OpenApiCustomizer openApiExcludedPathsCustomizer() {
        Set<String> excludes = webProperties.getOpenApi().getPathsToExclude();
        return openApi -> {
            if (excludes == null || excludes.isEmpty() || openApi.getPaths() == null) {
                return;
            }
            openApi.getPaths().keySet().removeIf(excludes::contains);
        };
    }
}
