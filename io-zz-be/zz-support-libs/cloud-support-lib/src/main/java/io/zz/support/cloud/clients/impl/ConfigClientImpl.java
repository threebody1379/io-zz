package io.zz.support.cloud.clients.impl;

import io.zz.support.common.cloud.ConfigClient;
import io.zz.support.cloud.config.CloudProperties;
import io.zz.support.common.cache.TimerRefreshCache;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.cloud.vo.ConfigDict;
import lombok.Builder;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.stream.Collectors;

public class ConfigClientImpl implements ConfigClient {
    private final TimerRefreshCache<Map<String, ConfigDict.ConfigValue>> timerRefreshCache;
    private final AtomicLong watermark = new AtomicLong(0L);


    @Builder
    public ConfigClientImpl(
            CloudProperties.Endpoint endpoint,
            ScheduledThreadPoolExecutor executor,
            Function<Long, ConfigDict> supplier) {
        CloudProperties.Endpoint point = Optional.ofNullable(endpoint).orElse(CloudProperties.Endpoint.EMPTY);
        Long intervalSecs = Optional.ofNullable(point.getConfig().get("intervalSecs"))
                .map(e -> Long.parseLong(e.toString()))
                .orElse(60L);
        Long initialDelaySecs = Optional.ofNullable(point.getConfig().get("initialDelaySecs"))
                .map(e -> Long.parseLong(e.toString()))
                .orElse(10L);

        this.timerRefreshCache = new TimerRefreshCache<>("io-zz-suport-cloud-config-cache",
                TimeUnit.SECONDS.toMillis(intervalSecs), TimeUnit.SECONDS.toMillis(initialDelaySecs), executor, () -> {
            ConfigDict configDict = supplier.apply(watermark.get());
            if (configDict == null) {
                // 无变化：返回 null，TimerRefreshCache 保留旧缓存
                return null;
            }
            watermark.set(configDict.getVersion());
            return configDict.getValues().stream()
                    .collect(Collectors.toMap(ConfigDict.ConfigValue::getCode, Function.identity()));
        });
    }


    @Override
    public <T> T getConfig(String code, Class<T> t, T defaultValue) {
        Map<String, ConfigDict.ConfigValue> configs = timerRefreshCache.get();
        if (configs == null) {
            return defaultValue;
        }
        ConfigDict.ConfigValue configValue = configs.get(code);
        if (configValue == null || configValue.getValue() == null) {
            return defaultValue;
        }
        ConfigDict.ConfigValue.ValueType valueType = configValue.getValueType();
        try {
            if (valueType == ConfigDict.ConfigValue.ValueType.TEXT) {
                return t.cast(configValue.getValue());
            }
            // JSON_OBJECT / JSON_ARRAY：按目标类型反序列化
            return JsonUtil.toObject(configValue.getValue(), t);
        } catch (Exception e) {
            return defaultValue;
        }
    }
}
