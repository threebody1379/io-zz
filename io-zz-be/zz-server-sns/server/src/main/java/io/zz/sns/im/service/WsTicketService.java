package io.zz.sns.im.service;

import io.zz.support.common.web.context.ZzAccount;

/**
 * WebSocket 握手用的一次性 ticket（Redis，短 TTL）。
 */
public interface WsTicketService {

    String issue(ZzAccount account);

    /** 消费 ticket；不存在 / 已过期 / 已消费返回 null */
    ZzAccount consume(String ticket);
}
