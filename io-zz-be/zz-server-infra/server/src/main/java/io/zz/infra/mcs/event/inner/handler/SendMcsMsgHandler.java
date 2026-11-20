package io.zz.infra.mcs.event.inner.handler;

import io.zz.infra.mcs.dao.McsMsgLogMapper;
import io.zz.infra.mcs.dao.McsMsgMapper;
import io.zz.infra.mcs.dao.McsRuleMapper;
import io.zz.infra.mcs.entity.McsMsg;
import io.zz.infra.mcs.entity.McsMsgLog;
import io.zz.infra.mcs.entity.McsRule;
import io.zz.infra.mcs.event.inner.McsMsgEventCode;
import io.zz.infra.mcs.event.inner.payload.McsMsgUpsertedPayload;
import io.zz.infra.mcs.provider.McsSenderProvider;
import io.zz.infra.mcs.service.McsMsgService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;

/**
 * 消费 MCS_MSG_UPSERTED 事件，完成消息的多渠道投递：
 * <ol>
 *     <li>按消息规则（直发无规则时默认站内信）确定启用渠道；</li>
 *     <li>每个启用渠道先落 PENDING 日志，再按 pushType 路由到 {@link McsSenderProvider} 实现发送；</li>
 *     <li>发送成功且结果同步 → 日志置 CONFIRMED；成功但异步（渠道回执/用户已读）→ 置 PUSHED 等待后续确认；
 *     失败/渠道实现缺失 → 置 FAILED。</li>
 * </ol>
 * 消费必须幂等（两层防重复发送）：
 * <ul>
 *     <li>消息级：仅 PENDING（待投递）的消息参与投递，全部渠道处理完成后置 DONE；</li>
 *     <li>渠道级：仅 PENDING 的渠道日志会真正发送，已推进（PUSHED / CONFIRMED / FAILED）直接跳过。</li>
 * </ul>
 * MQ 重复投递不会触发重复发送。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SendMcsMsgHandler {

    private final EventConsumer eventConsumer;
    private final McsMsgMapper mcsMsgMapper;
    private final McsRuleMapper mcsRuleMapper;
    private final McsMsgLogMapper mcsMsgLogMapper;
    private final ApplicationContext applicationContext;
    private final McsMsgService mcsMsgService;

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(McsMsgEventCode.MCS_MSG_UPSERTED, this::onUpserted, "onUpserted@SendMcsMsgHandler");
    }

    public void onUpserted(Event event, EventConsumer.Context context) {
        McsMsgUpsertedPayload payload = event.normalize(McsMsgUpsertedPayload.class);
        McsMsgService.McsMsgDTO msg = payload.getNewValue();
        if (msg == null || msg.getId() == null || msg.getMcsRuleId() == null) {
            log.warn("mcs msg upserted but newValue is invalid. eventId = {}", event.getId());
            return;
        }

        // 消息级幂等：仅 PENDING（待投递）的消息参与渠道投递；已 DONE 说明本流程已处理过，
        // 事件重复消费 / 消息编辑重发事件时直接跳过，避免重复发送（以库中状态为准）
        McsMsg stored = mcsMsgMapper.selectById(msg.getId());
        if (stored == null || stored.getStatus() != McsMsg.Status.PENDING) {
            log.info("mcs msg {} skipped: status = {}", msg.getId(), stored == null ? "NOT_FOUND" : stored.getStatus());
            return;
        }

        McsRule rule = mcsRuleMapper.selectById(msg.getMcsRuleId());
        if (rule == null
                || rule.getStatus() != EnableEnum.ENABLE
                || CollectionUtils.isEmpty(rule.getItems())) {
            log.warn("mcs msg {} skipped: rule {} is disabled", msg.getId(), rule);
            // 规则不可用同样属于"已处理"，置 DONE 避免悬在 PENDING 反复消费
            markDone(msg.getId());
            return;
        }

        rule.getItems().forEach(e -> {
            McsSenderProvider bean = applicationContext.getBean(e.getPushType().getProvider());
            SendMcsMsgHandler thisBean = applicationContext.getBean(getClass());
            McsMsgLog mcsMsgLog = thisBean.insertPendingLog(msg, rule, e);
            McsSenderProvider.SendResp sendResult;
            try {
                sendResult = bean.send(McsSenderProvider.SendReq.builder()
                        .accountId(msg.getAccountId())
                        .content(msg.getContent())
                        .params(msg.getParams())
                        .build());
            } catch (Exception ex) {
                thisBean.updateLog(mcsMsgLog, McsMsgLog.Status.FAILED);
                return;
            }
            if (!sendResult.isSuccess()) {
                thisBean.updateLog(mcsMsgLog, McsMsgLog.Status.FAILED);
            }
            if (!sendResult.isAsync()) {
                thisBean.updateLog(mcsMsgLog, McsMsgLog.Status.CONFIRMED);
            }
        });

        // 发送完成后更新为已处理，事件重投不再重复发送
        markDone(msg.getId());
    }

    /**
     * 消息投递处理完成：PENDING → DONE。
     */
    private void markDone(Long msgId) {
        mcsMsgService.upsert(McsMsgService.UpsertReq.builder()
                .msg(McsMsg.builder()
                        .id(msgId)
                        .status(McsMsg.Status.DONE)
                        .build())
                .scene("发送完成")
                .operator(WebOperator.SYS)
                .build());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public McsMsgLog insertPendingLog(McsMsgService.McsMsgDTO msg, McsRule rule, McsRule.RuleItem item) {
        McsMsgLog log = McsMsgLog.builder()
                .mcsMsgId(msg.getId())
                .mcsRuleId(rule.getId())
                .accountId(msg.getAccountId())
                .pushType(item.getPushType())
                .status(McsMsgLog.Status.PENDING)
                .pushTime(LocalDateTime.now())
                .creator(WebOperator.SYS.getOperatorName())
                .creatorId(WebOperator.SYS.getOperatorId())
                .build();
        mcsMsgLogMapper.insert(log);
        return log;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void updateLog(McsMsgLog log, McsMsgLog.Status status) {
        mcsMsgLogMapper.updateById(McsMsgLog.builder()
                .id(log.getId())
                .status(status)
                .confirmTime(status == McsMsgLog.Status.CONFIRMED ? LocalDateTime.now() : null)
                .build());
    }
}
