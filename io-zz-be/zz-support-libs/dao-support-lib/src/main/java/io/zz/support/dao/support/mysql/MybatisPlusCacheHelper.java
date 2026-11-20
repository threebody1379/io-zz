package io.zz.support.dao.support.mysql;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.google.common.base.Preconditions;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.Maps;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;

import java.io.Serializable;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 *通过basempper 读取 mysql 中数据，并缓存LoadingCache中
 * 提供了 2 中构建方式
 * <ul>
 *     <li>
 *         <p>IdBuilder</p><br/>
 *         LoadingCache<Long, List<Account>> cache = MybatisPlusCache.KeyBuilder.<Account, Long>builder()
 *                 .expire(Duration.ofMinutes(5)).maxSize(100L).baseMapper(mapper)
 *                 .keyFunction(Account::gtiId).build().toLoadingCache();
 *     </li>
 *     <li>
 *         <p>AllBuilder</p><br/>
 *         LoadingCache<Long, List<Account>> cache = MybatisPlusCache.AllBuilder.<Account, Long>builder()
 *         .expire(Duration.ofMinutes(5)).maxSize(100L).baseMapper(mapper)
 *         .queryBuilder(k -> new QueryWrapper<Account>())
 *         .entityFilter(e -> false)
 *         .build()
 *         .toLoadingCache();
 *     </li>
 * </ul>
 *
 *
 */
public class MybatisPlusCacheHelper {

    @Builder
    @AllArgsConstructor
    public static class KeyBuilder<T, K extends Serializable> {
        @NonNull
        private BaseMapper<T> baseMapper;
        @NonNull
        private Long maxSize;
        @NonNull
        private Duration expire;
        @NonNull
        SFunction<T, K> keyFunction;

        public LoadingCache<K, Optional<T>> toLoadingCache() {
            return CacheBuilder.newBuilder()
                    .expireAfterWrite(expire)
                    .maximumSize(maxSize)
                    .recordStats()
                    .build(new CacheLoader<K, Optional<T>>() {
                        @Override
                        public Optional<T> load(K key) throws Exception {
                            return Optional.ofNullable(baseMapper.selectOne(Wrappers.<T>lambdaQuery().eq(keyFunction, key)));
                        }

                        @Override
                        public Map<K, Optional<T>> loadAll(Iterable<? extends K> keys) throws Exception {
                            LambdaQueryWrapper<T> query = Wrappers.<T>lambdaQuery().in(keyFunction, ImmutableList.copyOf(keys));
                            Map<K, T> rows = baseMapper.selectList(query).stream().collect(Collectors.toMap(keyFunction, e -> e));
                            Map<K, Optional<T>> res = Maps.newHashMapWithExpectedSize(rows.size());
                            for (K key : keys) {
                                res.put(key, Optional.ofNullable(rows.get(key)));
                            }
                            return res;
                        }
                    });
        }
    }

    @Builder
    @AllArgsConstructor
    public static class AllBuilder<T, K extends Serializable> {
        @NonNull
        private BaseMapper<T> baseMapper;
        @NonNull
        private Long maxSize;
        @NonNull
        private Duration expire;
        /**
         * 查询 QueryWrapper 构建器
         */
        Function<K, Wrapper<T>> queryBuilder;

        /**
         * 实体过滤器
         */
        Predicate<T> entityFilter;

        public <R> LoadingCache<K, List<R>> toLoadingCache(@NonNull Function<T, R> entityConverter) {
            return CacheBuilder.newBuilder()
                    .expireAfterWrite(expire)
                    .maximumSize(maxSize)
                    .recordStats()
                    .build(new CacheLoader<K, List<R>>() {
                        @Override
                        public List<R> load(K key) throws Exception {
                            Wrapper<T> query = null;
                            if (queryBuilder != null) {
                                query = queryBuilder.apply(key);
                            }
                            List<T> res = baseMapper.selectList(query);
                            if (entityFilter != null) {
                                res = res.stream().filter(entityFilter).collect(Collectors.toList());
                            }
                            return res.stream().map(e -> entityConverter.apply(e)).collect(Collectors.toList());
                        }
                    });
        }

        public LoadingCache<K, List<T>> toLoadingCache() {
            return toLoadingCache(e->e);
        }
    }
}
