package io.zz.flow.instance.event.outer;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 订阅 uc-server 的对外事件码（事件码由发送方服务名 + 事件名 + 版本拼接）。
 * <p>
 * 与 uc 的 {@code event/inner} 下同名事件保持 eventName / version 一致；
 * 本服务不依赖 uc-server 的事件体类，事件内容按宽松方式解析（见 handler）。
 * <p>
 * 注意：事件框架的 {@code serverName} 缺省由发送方 {@code appRuntime} 补齐，
 * 因此跨服务订阅必须显式覆写 {@link #getServerName()}，否则注册的是 flow-server 自己的事件码。
 */
@Getter
@AllArgsConstructor
public enum UcEventCode implements IEventCode {

    ORG_UPSERTED("org-upserted", "组织变更"),
    ROLE_UPSERTED("role-upserted", "角色变更"),
    USER_UPSERTED("user-upserted", "用户变更（含部门 / 角色成员调整）"),
    ;

    private static final String UC_SERVER = "uc-server";

    private final String eventName;
    private final String desc;

    @Override
    public String getServerName() {
        return UC_SERVER;
    }
}
