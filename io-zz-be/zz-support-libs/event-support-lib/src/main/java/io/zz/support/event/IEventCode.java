package io.zz.support.event;

import org.apache.commons.lang3.StringUtils;

public interface IEventCode {
    String SPLITTER = ":";

    default String getServerName(){
        return StringUtils.EMPTY;
    }

    String getEventName();

    default Integer getVersion() {
        return 1;
    }

    default String getEventCodeName() {
        return getServerName() + SPLITTER + getEventName() + SPLITTER + getVersion();
    }

}
