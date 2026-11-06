package io.zz.ecs.order.event.inner.handler;

import io.zz.ecs.member.benefit.event.inner.MemberBenefitEventCode;
import io.zz.ecs.member.benefit.event.inner.payload.MemberBenefitUpsertedPayload;
import io.zz.ecs.member.benefit.service.MemberBenefitService;
import io.zz.ecs.order.fulfill.FulfillCallbackExecutor;
import io.zz.ecs.order.fulfill.FulfillProcessor;
import io.zz.ecs.order.fulfill.impl.BenefitFulfillProcessor;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/**
 * 权益消息 → 订单行履约：只认订单履约自动发放的权益（{@code sourceNo} 经
 * {@link BenefitFulfillProcessor#isOrderFulfillSource(String)} 判定为订单履约来源，且为新建），
 * 人工 / 活动发放不回写订单。过滤后构造 BENEFIT 路径的回调上下文，
 * 交给 {@link FulfillCallbackExecutor#process} 分发并统一推进行状态。
 * <p>
 * 与会员域的日志 handler 订阅同一事件码（消费者按事件码保存全部 handler），本 handler 用独立别名注册，
 * 不解析权益变更字段、不写会员侧数据。消费失败向上抛出由 MQ 重试；
 * handler 别名固定格式 "onEvent@OrderBenefitFulfillHandler"。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderBenefitFulfillHandler {
    private final EventConsumer eventConsumer;
    private final FulfillCallbackExecutor fulfillCallbackExecutor;

    public void onEvent(Event event, EventConsumer.Context context) {
        MemberBenefitUpsertedPayload payload = event.normalize(MemberBenefitUpsertedPayload.class);
        MemberBenefitService.MemberBenefitDTO newValue = payload == null ? null : payload.getNewValue();
        // 权益状态变更（oldValue 非空）不是「发放」，不推进履约
        if (newValue == null || payload.getOldValue() != null) {
            return;
        }
        String sourceNo = newValue.getSourceNo();
        String benefitCode = newValue.getCode();
        if (StringUtils.isBlank(sourceNo) || StringUtils.isBlank(benefitCode)
                || !BenefitFulfillProcessor.isOrderFulfillSource(sourceNo)) {
            return;
        }
        try {
            fulfillCallbackExecutor.process(FulfillProcessor.FulfillCallbackContext.builder()
                    .path(FulfillProcessor.FulfillPath.BENEFIT)
                    .sourceNo(sourceNo)
                    .benefitCode(benefitCode)
                    .build());
        } catch (Exception e) {
            log.error("权益发放回写订单履约失败: sourceNo={}, benefitCode={}", sourceNo, benefitCode, e);
            throw e;
        }
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(MemberBenefitEventCode.MEMBER_BENEFIT_UPSERTED, this::onEvent,
                "onEvent@OrderBenefitFulfillHandler");
    }
}
