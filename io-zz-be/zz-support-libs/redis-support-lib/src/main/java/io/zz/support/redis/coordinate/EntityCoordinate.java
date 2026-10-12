package io.zz.support.redis.coordinate;

import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * 简单的全局实体协调客户端. 主要的目的是通过redis事件在不同服务和节点间处理需要实体协调一致的场景.
 * 例如A服务拥有某实体，B、C服务使用了该实体且做了本地缓存，希望A服务该实体变化时广播一个事件，B、C服务注册感知后可以按需清理自己服务节点的缓存
 */
public interface EntityCoordinate {
    /**
     * 广播通知一个协调事件
     *
     * @param event
     */
    void notify(PublishEntity event);

    /**
     * 注册一个interceptor处理协调事件
     *
     * @param interceptor
     */
    void register(CoordinateListener interceptor);

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class PublishEntity {
        /**
         * 事件的实体名
         */
        @NonNull
        String entityName;

        /**
         * 事件中该实体的标识key
         */
        @NonNull
        String entityKey;

        /**
         * 其他扩展信息
         */
        Map<String, Object> ext;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class SubscribeEntity extends PublishEntity {
        /**
         * 事件来源服务名, 默认自己
         */
        @NonNull
        String servername;

        public static SubscribeEntity of(String appName, PublishEntity event) {
            return SubscribeEntity.builder()
                    .servername(appName)
                    .entityName(event.getEntityName())
                    .entityKey(event.getEntityKey())
                    .ext(event.getExt())
                    .build();
        }
    }

    @NoArgsConstructor
    @AllArgsConstructor
    @Data
    @Builder
    class CoordinateListener {
        @NonNull
        Predicate<SubscribeEntity> filter;
        @NonNull
        Consumer<SubscribeEntity> consumer;
    }
}
