package io.zz.agent.rag.datasource;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.cache.RemovalListeners;
import com.google.common.cache.RemovalNotification;
import io.zz.agent.rag.entity.KnowledgeDataSource;
import io.zz.agent.rag.service.KnowledgeDataSourceService;
import io.zz.support.common.exception.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Executors;

/**
 * 向量数据源派发中心：按 {@code code} 解析并返回对应的 {@link DataSourceProvider} 实现。
 * <p>
 * 解析链路：code → {@link KnowledgeDataSourceService} 查出 {@link KnowledgeDataSource}
 * → 取其 {@link KnowledgeDataSource.Type#getClazz()} → 从容器取原型 Bean → {@link DataSourceProvider#init} 绑定配置。
 * 结果按 code 缓存，避免重复建立连接；新增向量库类型只需在 {@link KnowledgeDataSource.Type} 登记，无需改动本类。
 */
@Component
@RequiredArgsConstructor
public class DataSourceService {

    private final KnowledgeDataSourceService knowledgeDataSourceService;
    private final ApplicationContext applicationContext;

    private final LoadingCache<String, DataSourceProvider> cache = CacheBuilder.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(10))
            .removalListener(RemovalListeners.asynchronous(
                    (RemovalNotification<String, DataSourceProvider> notification) ->
                            Optional.ofNullable(notification.getValue()).ifPresent(DataSourceProvider::close),
                    Executors.newSingleThreadExecutor(r -> {
                        Thread t = new Thread(r, "vector-datasource-client-closer");
                        t.setDaemon(true);
                        return t;
                    })))
            .build(new CacheLoader<>() {
                @Override
                public DataSourceProvider load(String code) {
                    KnowledgeDataSource dataSource = Optional.ofNullable(knowledgeDataSourceService
                                    .list(KnowledgeDataSourceService.ListReq.builder().code(code).build()).stream()
                                    .findFirst().orElse(null))
                            .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("向量数据源不存在[{}]", code));
                    DataSourceProvider provider = applicationContext.getBean(dataSource.getType().getClazz());
                    provider.init(dataSource);
                    return provider;
                }
            });

    /**
     * 根据 code 获取对应的向量数据源实现（首次访问会建立连接并缓存）。
     */
    public DataSourceProvider getProvider(String code) {
        return cache.getUnchecked(code);
    }

    /**
     * 应用关闭时清空缓存，触发各 provider 的 {@link DataSourceProvider#close()} 释放底层连接。
     */
    @PreDestroy
    public void destroy() {
        cache.invalidateAll();
    }
}
