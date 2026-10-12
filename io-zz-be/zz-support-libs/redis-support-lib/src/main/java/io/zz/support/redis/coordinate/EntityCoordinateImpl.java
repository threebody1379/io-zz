package io.zz.support.redis.coordinate;

import com.google.common.collect.Lists;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.json.JsonUtil;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.redisson.api.listener.MessageListener;

import java.util.List;

/**
 * 简单的全局实体协调客户端. 主要的目的是通过redis事件在不同服务和节点间处理需要实体协调一致的场景.
 * 例如A服务拥有某实体，B、C服务使用了该实体且做了本地缓存，希望A服务该实体变化时广播一个事件，B、C服务注册感知后可以按需清理自己服务节点的缓存
 */
@Slf4j
public class EntityCoordinateImpl implements EntityCoordinate {
    private static final String TOPIC_BASE = "support:entity_coordinate";
    private final RTopic topic;
    private final AppRuntime appRuntime;
    private final List<CoordinateListener> listeners = Lists.newArrayList();

    @Builder
    public EntityCoordinateImpl(AppRuntime appRuntime, RedissonClient redissonClient) {
        this.appRuntime = appRuntime;
        // AppRuntime 可能缺失（未启用 web/gateway 模块时），退化为基础 topic，保证启动不 NPE
        String topicName = appRuntime == null ? TOPIC_BASE : appRuntime.buildPrefixKey(TOPIC_BASE, appRuntime.getServername());
        topic = redissonClient.getTopic(topicName);

        topic.addListener(SubscribeEntity.class, new MessageListener<SubscribeEntity>() {
            @Override
            public void onMessage(CharSequence channel, SubscribeEntity msg) {
                listeners.forEach(h -> {
                    try {
                        if (h.getFilter().test(msg)) {
                            h.getConsumer().accept(msg);
                        }
                    } catch (Exception ex) {
                        log.error("========EntityCoordinate handle event got error: {}", JsonUtil.toJsonString(msg), ex);
                    }
                });
            }
        });
    }

    @Override
    public void notify(PublishEntity event) {
        String appName = appRuntime == null ? "unknown" : appRuntime.getServername();
        topic.publish(SubscribeEntity.of(appName, event));
    }

    @Override
    public void register(CoordinateListener interceptor) {
        listeners.add(interceptor);
    }
}
