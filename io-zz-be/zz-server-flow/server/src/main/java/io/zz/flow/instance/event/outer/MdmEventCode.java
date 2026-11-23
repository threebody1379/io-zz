package io.zz.flow.instance.event.outer;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 订阅 mdm-server 的对外事件码。
 *
 * <p>跨服务订阅必须显式覆写 {@link #getServerName()}，否则注册的是 flow-server 自己的事件码。
 */
@Getter
@AllArgsConstructor
public enum MdmEventCode implements IEventCode {

    ORG_UPSERTED("mdm-org-upserted", "组织变更"),
    PERSON_UPSERTED("mdm-person-upserted", "人员变更"),
    ;

    private static final String MDM_SERVER = "mdm-server";

    private final String eventName;
    private final String desc;

    @Override
    public String getServerName() {
        return MDM_SERVER;
    }
}
