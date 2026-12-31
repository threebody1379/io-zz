package io.zz.member.coupon.event.inner.handler;

import com.google.common.collect.MapDifference;
import io.zz.member.coupon.entity.MemberCoupon;
import io.zz.member.coupon.event.inner.CouponEventCode;
import io.zz.member.coupon.event.inner.payload.MemberCouponUpsertedPayload;
import io.zz.member.coupon.service.MemberCouponService;
import io.zz.member.core.entity.MemberLog;
import io.zz.member.core.service.MemberLogService;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.utils.LogSummaryUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 会员优惠券变更 → 会员领域通用日志（refType=COUPON）。
 * 核销动作本身由 use 入口写 action=USE 日志，本 handler 补写状态变更的字段级日志。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MemberCouponHandler {
    private final EventConsumer eventConsumer;
    private final MemberLogService memberLogService;

    private List<LogSummaryUtils.Maker<MemberCouponService.MemberCouponDTO>> makers = List.of();

    public void onEvent(Event event, EventConsumer.Context context) {
        MemberCouponUpsertedPayload payload = event.normalize(MemberCouponUpsertedPayload.class);
        MemberCouponService.MemberCouponDTO newValue = payload.getNewValue();
        MemberCouponService.MemberCouponDTO oldValue = payload.getOldValue();
        if (newValue == null) {
            return;
        }

        MapDifference<String, Object> difference = LogSummaryUtils.diff(oldValue, newValue);
        if (difference.areEqual()) {
            return;
        }
        List<String> summaries = LogSummaryUtils.make(difference, oldValue, newValue, makers);
        if (summaries.isEmpty()) {
            return;
        }

        String content = String.join("\n", summaries);
        if (StringUtils.isNotBlank(payload.getScene())) {
            content += ". 场景: " + payload.getScene();
        }

        String fromStatus = oldValue == null || oldValue.getStatus() == null
                ? null : oldValue.getStatus().name();
        String toStatus = newValue.getStatus() == null ? null : newValue.getStatus().name();
        MemberLog.Action action = oldValue == null
                ? MemberLog.Action.CREATE
                : (Objects.equals(fromStatus, toStatus)
                        ? MemberLog.Action.UPDATE : MemberLog.Action.STATUS_CHANGE);

        memberLogService.record(MemberLogService.RecordReq.builder()
                .refType(MemberLog.RefType.COUPON)
                .refId(newValue.getId())
                .refNo(newValue.getCode())
                .memberId(newValue.getMemberId())
                .action(action)
                .fromStatus(fromStatus)
                .toStatus(toStatus)
                .content(StringUtils.abbreviate(content, 512))
                .eventId(payload.getEventId())
                .operator(Optional.ofNullable(payload.getOperator()).orElse(WebOperator.SYS))
                .build());
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(CouponEventCode.MEMBER_COUPON_UPSERTED,
                this::onEvent, "onEvent@MemberCouponHandler");

        makers = List.<LogSummaryUtils.Maker<MemberCouponService.MemberCouponDTO>>of(
                LogSummaryUtils.InsertMaker.<MemberCouponService.MemberCouponDTO>builder()
                        .key("id")
                        .name("会员优惠券")
                        .reader(MemberCoupon::getName)
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberCouponService.MemberCouponDTO>builder()
                        .key("name")
                        .name("券名称")
                        .reader(MemberCoupon::getName)
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberCouponService.MemberCouponDTO>builder()
                        .key("type")
                        .name("券类型")
                        .reader(e -> e.getType() == null ? StringUtils.EMPTY : e.getType().getDesc())
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberCouponService.MemberCouponDTO>builder()
                        .key("status")
                        .name("状态")
                        .reader(e -> e.getStatus() == null ? StringUtils.EMPTY : e.getStatus().getDesc())
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberCouponService.MemberCouponDTO>builder()
                        .key("source")
                        .name("发放来源")
                        .reader(e -> e.getSource() == null ? StringUtils.EMPTY : e.getSource().getDesc())
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberCouponService.MemberCouponDTO>builder()
                        .key("sourceNo")
                        .name("来源单号")
                        .reader(MemberCoupon::getSourceNo)
                        .build(),
                LogSummaryUtils.CompoundMaker.<MemberCouponService.MemberCouponDTO>builder()
                        .keys(Set.of("effectiveTime", "expireTime", "grantTime"))
                        .name("有效期")
                        .reader(e -> String.format("%s ~ %s",
                                String.valueOf(e.getEffectiveTime()), String.valueOf(e.getExpireTime())))
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberCouponService.MemberCouponDTO>builder()
                        .key("useTime")
                        .name("核销时间")
                        .reader(e -> String.valueOf(e.getUseTime()))
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberCouponService.MemberCouponDTO>builder()
                        .key("orderNo")
                        .name("核销订单")
                        .reader(MemberCoupon::getOrderNo)
                        .build(),
                LogSummaryUtils.KeyPatternMaker.<MemberCouponService.MemberCouponDTO>builder()
                        .keyPattern("config*")
                        .name("券配置")
                        .reader(e -> JsonUtil.toJsonString(e.getConfig()))
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberCouponService.MemberCouponDTO>builder()
                        .key("summary")
                        .name("摘要")
                        .reader(MemberCoupon::getSummary)
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberCouponService.MemberCouponDTO>builder()
                        .key("remark")
                        .name("备注")
                        .reader(MemberCoupon::getRemark)
                        .build()
        );
    }
}
