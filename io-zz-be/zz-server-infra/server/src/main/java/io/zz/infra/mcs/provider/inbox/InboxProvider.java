package io.zz.infra.mcs.provider.inbox;

import io.zz.infra.mcs.entity.McsRule;
import io.zz.infra.mcs.provider.McsSenderProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 站内信渠道：无需外发（mcs_msg 落库即用户可见），直接返回成功。
 * <p>
 * 返回 async = true：已投递(PUSHED)，是否"确认(CONFIRMED)"由用户已读动作异步决定
 * （已读确认入口在 McsMsgLog 的 INBOX 渠道上维护 confirmTime）。
 */
@Slf4j
@Component
public class InboxProvider implements McsSenderProvider {

    @Override
    public SendResp send(SendReq sendReq) {
        return SendResp.builder()
                .success(true)
                .async(true)
                .build();
    }
}
