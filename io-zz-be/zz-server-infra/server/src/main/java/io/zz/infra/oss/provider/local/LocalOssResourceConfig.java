package io.zz.infra.oss.provider.local;

import io.zz.infra.oss.dao.OssProviderMapper;
import io.zz.infra.oss.entity.OssProvider;
import io.zz.infra.oss.entity.OssProvider.LocalConfig;
import io.zz.support.common.json.JsonUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * 本地存储（LOCAL）静态资源映射（启动期注册）。
 * <p>
 * 通过 Spring 原生的 {@link WebMvcConfigurer#addResourceHandlers} 注册，复用内置
 * {@code SimpleUrlHandlerMapping} 与 {@link org.springframework.web.servlet.resource.ResourceHttpRequestHandler}，
 * 因此全局拦截器（含登录拦截的 exclude 规则、traceId 等）全部原生生效，无需自造 HandlerMapping。
 * <p>
 * 资源读取完全复用 Spring 的能力（路径穿越防护、Last-Modified、Range 支持）。
 * <p>
 * 限制：provider 配置在运行期变更后需<b>重启</b>才能生效（映射无法热变更）。
 * 仅适用于本地/单节点部署：多节点时请求落到没有该目录的节点会 404，生产请用 AliOSS/MinIO。
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class LocalOssResourceConfig implements WebMvcConfigurer {

    private final OssProviderMapper ossProviderMapper;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 忽略租户过滤，启动期装载所有已启用的 LOCAL 服务商
        List<OssProvider> locals = ossProviderMapper.listAllLocalProvider();

        locals.stream().map(e -> {
                    LocalConfig localConfig = JsonUtil.convert(e.getConfig(), LocalConfig.class);
                    return Pair.of(resolveUrlPattern(e.getEndpoint()), localConfig.getRootPath());
                })
                .filter(p -> StringUtils.isNoneBlank(p.getKey(), p.getValue()))
                .distinct()
                .forEach(e -> {
                    log.info("注册本地存储静态资源映射: {} -> file:{}/", e.getKey(), e.getValue());
                    registry.addResourceHandler(e.getKey())
                            .addResourceLocations("file:" + e.getValue() + "/");
                });

    }

    /**
     * 解析 endpoint 的路径前缀为 url 模式：{@code http://host:port/oss-local} → {@code /oss-local/**}。
     * 路径为空或仅为根（会遮蔽所有业务接口）时返回 null。
     */
    private String resolveUrlPattern(String endpoint) {
        if (StringUtils.isBlank(endpoint)) {
            return null;
        }
        String raw = endpoint.trim();
        int schemeIndex = raw.indexOf("://");
        if (schemeIndex >= 0) {
            raw = raw.substring(schemeIndex + 3);
        }
        int slash = raw.indexOf('/');
        String path = (slash < 0) ? "" : raw.substring(slash).replaceAll("/+$", "");
        if (StringUtils.isBlank(path) || "/".equals(path)) {
            return null;
        }
        return path + "/**";
    }
}
