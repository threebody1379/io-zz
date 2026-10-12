package io.zz.support.event;

import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.utils.UUIDBuilder;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

@Getter
public class Event implements Serializable {
    private final String id;

    @Setter
    private String eventCode;

    private final LocalDateTime time;

    private final Serializable data;

    @Builder
    public Event(String eventCode, Serializable data) {
        Zssert.checkNonNull(data, "事件数据不能为空");
        Zssert.checkNonNull(eventCode, "事件码不能为空");
        this.id = UUIDBuilder.generateLongUuid();
        this.time = LocalDateTime.now();

        this.data = data;
        this.eventCode = eventCode;
    }


    public String toJsonString() {
        return JsonUtil.toJsonString(this);
    }


    public <T> T normalize(Class<T> clazz) {
        return JsonUtil.toObject(JsonUtil.toJsonString(data), clazz);
    }
}
