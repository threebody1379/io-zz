package io.zz.support.excel.config;

import com.alibaba.ttl.threadpool.TtlExecutors;
import io.zz.support.common.cloud.DtsTaskClient;
import io.zz.support.common.cloud.OssClient;
import io.zz.support.excel.exportor.ExporterBuilder;
import io.zz.support.excel.exportor.impl.ExporterBuilderImpl;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.util.concurrent.Executor;

/**
 * excel-support-lib 自动装配：向容器暴露 {@link ExporterBuilder}，
 * 业务侧直接注入即可构建并导出 Excel，例如：
 * <pre>{@code
 * @RequiredArgsConstructor
 * public class XxxService {
 *     private final ExporterBuilder exporterBuilder;
 *
 *     public void export(OutputStream out) {
 *         exporterBuilder.build(meta).exportSync(out);
 *     }
 * }
 * }</pre>
 * <p>
 * 可通过 {@code io.zz.support.excel.enabled=false} 关闭自动装配。
 */
@AutoConfiguration
@EnableConfigurationProperties(ExcelProperties.class)
@ConditionalOnProperty(prefix = ExcelProperties.PREFIX, name = "enabled", havingValue = "true", matchIfMissing = true)
public class ExcelConfig {

    @Bean
    @ConditionalOnMissingBean
    public ExporterBuilder exporterBuilder(ObjectProvider<OssClient> ossClientProvider,
                                           ObjectProvider<DtsTaskClient> dtsTaskClientProvider,
                                           @Qualifier("applicationTaskExecutor") ObjectProvider<Executor> executorProvider) {
        // 优先使用 Spring 默认任务线程池；缺失（或存在多个 Executor 候选）时降级为同步执行
        Executor executor = executorProvider.getIfAvailable(() -> command -> command.run());
        // 包一层 TTL 执行器：提交任务时捕获 ZzContext 等线程上下文，执行线程自动回放，
        // 这样异步导出的后台线程也能读到 ZzAccount / servername
        Executor ttlExecutor = TtlExecutors.getTtlExecutor(executor);
        return new ExporterBuilderImpl(ossClientProvider.getIfAvailable(),
                dtsTaskClientProvider.getIfAvailable(), ttlExecutor);
    }
}
