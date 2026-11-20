package io.zz.support.cloud.clients.impl;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import io.zz.support.common.cloud.PermissionClient;
import lombok.Builder;

import java.time.Duration;
import java.util.Optional;
import java.util.function.Function;

public class PermissionClientImpl implements PermissionClient {

    private final Function<Long, PermissionVO> supplier;

    private final LoadingCache<Long, PermissionVO> permissionCache = CacheBuilder.newBuilder()
            .maximumSize(1000)
            .expireAfterAccess(Duration.ofMinutes(10))
            .build(new CacheLoader<>() {
                @Override
                public PermissionVO load(Long key) throws Exception {
                    return Optional.ofNullable(supplier.apply(key)).orElse(PermissionVO.EMPTY);
                }
            });

    @Builder
    public PermissionClientImpl(Function<Long, PermissionVO> supplier) {
        this.supplier = supplier;
    }

    @Override
    public PermissionVO getPermission(Long accountId) {
        return permissionCache.getUnchecked(accountId);
    }
}
