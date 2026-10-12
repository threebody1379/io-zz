package io.zz.support.event;


import io.zz.support.event.consumer.EventConsumer;

import java.util.List;

public interface EventHandler {

    void onEvent(Event event, EventConsumer.Context context);

    default void onEvents(List<Event> events, EventConsumer.Context context){
        throw new UnsupportedOperationException();
    }
}