package io.zz.support.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventCode implements IEventCode {
    String serverName;

    String eventName;

    Integer version;

    public static EventCode of(String eventCodeName) {
        String[] parts = eventCodeName.split(EventCode.SPLITTER);
        return EventCode.builder()
                .serverName(parts.length > 0 ? parts[0] : "")
                .eventName(parts.length > 1 ? parts[1] : "")
                .version(parts.length > 2 ? Integer.parseInt(parts[2]) : 0)
                .build();
    }

    public static EventCode of(IEventCode eventCode) {
        return EventCode.builder()
                .serverName(eventCode.getServerName())
                .eventName(eventCode.getEventName())
                .version(eventCode.getVersion())
                .build();
    }
}
