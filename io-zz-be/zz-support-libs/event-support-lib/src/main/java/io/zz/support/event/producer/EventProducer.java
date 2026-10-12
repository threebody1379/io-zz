package io.zz.support.event.producer;

import io.zz.support.event.Event;
import io.zz.support.event.EventCode;
import io.zz.support.event.IEventCode;
import lombok.*;

import java.io.Serializable;
import java.util.Map;
import java.util.function.Consumer;

public interface EventProducer<Meta> {

    /**
     * 发送event
     */
    void send(IEventCode eventCode, Serializable data, Context<Meta> context);

    /**
     * 发送event，context信息使用默认的context
     */
    void send(IEventCode eventCode, Serializable data);

    @Getter
    @ToString
    @Builder(toBuilder = true)
    @NoArgsConstructor
    @AllArgsConstructor
    class Context<Meta> {

        IEventCode eventCode;

        private Meta meta;

        private Map<String, String> headers;

        private transient Consumer<ExceptionContext<Meta>> exceptionHandler;

        private boolean transactional;

        private String traceId;

        /** 直接使用JSONObject发送，会自动添加 Content-Type=application/json 然后，payload不会进行JSON.toJSONString的操作 */
        private Boolean sendAsJSONObject;

        private Boolean syncSending;
    }

    @NoArgsConstructor
    @AllArgsConstructor
    @Getter
    @Builder
    class ExceptionContext<Meta> {
        Context<Meta> context;
        Throwable throwable;
        Event event;
    }
}
