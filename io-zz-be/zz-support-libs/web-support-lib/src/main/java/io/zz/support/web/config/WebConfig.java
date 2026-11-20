package io.zz.support.web.config;

import io.zz.support.common.cloud.OplogClient;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.json.jackson.JacksonMapperConfig;
import io.zz.support.web.context.DataIsolationContextInterceptor;
import io.zz.support.web.context.ZzContextInterceptor;
import io.zz.support.web.exception.WebExceptionHandler;
import io.zz.support.web.log.ApiLogAspect;
import io.zz.support.web.resolvers.WebOperatorResolver;
import io.zz.support.web.resolvers.ZzClientResolver;
import io.zz.support.web.resolvers.ZzAccountResolver;
import io.zz.support.web.response.ResponseWrapperAdvice;
import io.zz.support.web.trace.TraceInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

@AutoConfiguration
@EnableConfigurationProperties(WebProperties.class)
@RequiredArgsConstructor
public class WebConfig {

    private final WebProperties webProperties;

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

    @Bean
    public JsonMapperBuilderCustomizer commonJsonMapperCustomizer() {
        return JacksonMapperConfig::configure;
    }

    /**
     * 接口日志切面：控制台日志 + 操作日志上报。
     * OplogClient 通过 ObjectProvider 获取——cloud 批量上报未启用（无 ServerCenter / 已关闭）时为 null，
     * 此时切面只打印控制台日志，不会因为没有上报器而启动失败。
     */
    @Bean
    @ConditionalOnBooleanProperty(value = "io.zz.support.web.log.enabled", havingValue = true, matchIfMissing = true)
    public ApiLogAspect apiLogAspect(ObjectProvider<OplogClient> oplogClientProvider) {
        return new ApiLogAspect(webProperties.getLog(), oplogClientProvider.getIfAvailable());
    }

    @Bean
    public ResponseWrapperAdvice responseWrapperAdvice(WebProperties webProperties) {
        return new ResponseWrapperAdvice(webProperties.getResponse().getIgnorePackages());
    }

    @Bean
    public WebExceptionHandler webExceptionHandler(AppRuntime appRuntime) {
        return new WebExceptionHandler(appRuntime);
    }

    /**
     * 注册用户上下文拦截器与 ZzAccount 参数解析器，公开路径通过 io.zz.support.web.context.exclude-paths 放行
     */
    @Bean
    public WebMvcConfigurer zzWebMvcConfigurer(WebProperties webProperties) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new TraceInterceptor());
                ZzContextInterceptor zzContextInterceptor = ZzContextInterceptor.builder()
                        .headerSourceMode(webProperties.getContext().getHeaderMode())
                        .secretKey(webProperties.getContext().getSecretKey())
                        .build();
                registry.addInterceptor(zzContextInterceptor)
                        .excludePathPatterns(webProperties.getContext().getExcludePathPatterns());
                registry.addInterceptor(new DataIsolationContextInterceptor());
            }

            @Override
            public void extendHandlerExceptionResolvers(List<HandlerExceptionResolver> resolvers) {
                // 置于链首：SSE 端点(produces=text/event-stream)异常时，@ExceptionHandler 返回的 ApiResp(JSON)
                // 与客户端 Accept 无法协商，Spring 会以 406 空响应结束；先固定 Content-Type 让异常跳过协商
                resolvers.add(0, new PresetJsonContentTypeExceptionResolver());
            }

            @Override
            public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
                resolvers.add(new ZzAccountResolver());
                resolvers.add(new WebOperatorResolver());
                resolvers.add(new ZzClientResolver());
            }
        };
    }

    /**
     * 异常响应固定为 JSON：客户端 Accept 只含 text/event-stream 等非 JSON 类型时（典型为 SSE 端点），
     * 异常处理返回的 ApiResp 会因内容协商失败变成 406 空响应；固定 Content-Type 后跳过协商。
     */
    static class PresetJsonContentTypeExceptionResolver implements HandlerExceptionResolver {

        @Override
        public ModelAndView resolveException(HttpServletRequest request, HttpServletResponse response,
                                             @Nullable Object handler, Exception ex) {
            if (response.getContentType() == null) {
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            }
            return null;
        }
    }
}
