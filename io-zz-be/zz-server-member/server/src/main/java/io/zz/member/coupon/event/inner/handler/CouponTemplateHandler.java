package io.zz.member.coupon.event.inner.handler;

import com.google.common.collect.MapDifference;
import io.zz.member.coupon.entity.CouponTemplate;
import io.zz.member.coupon.event.inner.CouponEventCode;
import io.zz.member.coupon.event.inner.payload.CouponTemplateUpsertedPayload;
import io.zz.member.coupon.service.CouponTemplateService;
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
 * 优惠券模板变更 → 会员领域通用日志（refType=COUPON_TEMPLATE）。
 * 字段级 diff 生成摘要，eventId 由 payload 携带，按 member_log.event_id 唯一键去重。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CouponTemplateHandler {
    private final EventConsumer eventConsumer;
    private final MemberLogService memberLogService;

    private List<LogSummaryUtils.Maker<CouponTemplateService.CouponTemplateDTO>> makers = List.of();

    public void onEvent(Event event, EventConsumer.Context context) {
        CouponTemplateUpsertedPayload payload = event.normalize(CouponTemplateUpsertedPayload.class);
        CouponTemplateService.CouponTemplateDTO newValue = payload.getNewValue();
        CouponTemplateService.CouponTemplateDTO oldValue = payload.getOldValue();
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
                .refType(MemberLog.RefType.COUPON_TEMPLATE)
                .refId(newValue.getId())
                .refNo(newValue.getCode())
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
        eventConsumer.registerHandler(CouponEventCode.COUPON_TEMPLATE_UPSERTED,
                this::onEvent, "onEvent@CouponTemplateHandler");

        makers = List.<LogSummaryUtils.Maker<CouponTemplateService.CouponTemplateDTO>>of(
                LogSummaryUtils.InsertMaker.<CouponTemplateService.CouponTemplateDTO>builder()
                        .key("id")
                        .name("优惠券模板")
                        .reader(CouponTemplate::getName)
                        .build(),
                LogSummaryUtils.SimpleMaker.<CouponTemplateService.CouponTemplateDTO>builder()
                        .key("name")
                        .name("名称")
                        .reader(CouponTemplate::getName)
                        .build(),
                LogSummaryUtils.SimpleMaker.<CouponTemplateService.CouponTemplateDTO>builder()
                        .key("type")
                        .name("券类型")
                        .reader(e -> e.getType() == null ? StringUtils.EMPTY : e.getType().getDesc())
                        .build(),
                LogSummaryUtils.SimpleMaker.<CouponTemplateService.CouponTemplateDTO>builder()
                        .key("grantType")
                        .name("发放方式")
                        .reader(e -> e.getGrantType() == null ? StringUtils.EMPTY : e.getGrantType().getDesc())
                        .build(),
                LogSummaryUtils.SimpleMaker.<CouponTemplateService.CouponTemplateDTO>builder()
                        .key("status")
                        .name("状态")
                        .reader(e -> e.getStatus() == null ? StringUtils.EMPTY : e.getStatus().getDesc())
                        .build(),
                LogSummaryUtils.SimpleMaker.<CouponTemplateService.CouponTemplateDTO>builder()
                        .key("totalCount")
                        .name("发行总量")
                        .reader(e -> String.valueOf(e.getTotalCount()))
                        .build(),
                LogSummaryUtils.SimpleMaker.<CouponTemplateService.CouponTemplateDTO>builder()
                        .key("issuedCount")
                        .name("已发放数量")
                        .reader(e -> String.valueOf(e.getIssuedCount()))
                        .build(),
                LogSummaryUtils.SimpleMaker.<CouponTemplateService.CouponTemplateDTO>builder()
                        .key("perMemberLimit")
                        .name("每人限领")
                        .reader(e -> String.valueOf(e.getPerMemberLimit()))
                        .build(),
                LogSummaryUtils.SimpleMaker.<CouponTemplateService.CouponTemplateDTO>builder()
                        .key("validDays")
                        .name("有效天数")
                        .reader(e -> String.valueOf(e.getValidDays()))
                        .build(),
                LogSummaryUtils.CompoundMaker.<CouponTemplateService.CouponTemplateDTO>builder()
                        .keys(Set.of("grantStartTime", "grantEndTime"))
                        .name("可发放时间")
                        .reader(e -> String.format("%s ~ %s",
                                String.valueOf(e.getGrantStartTime()), String.valueOf(e.getGrantEndTime())))
                        .build(),
                LogSummaryUtils.KeyPatternMaker.<CouponTemplateService.CouponTemplateDTO>builder()
                        .keyPattern("config*")
                        .name("券配置")
                        .reader(e -> JsonUtil.toJsonString(e.getConfig()))
                        .build(),
                LogSummaryUtils.SimpleMaker.<CouponTemplateService.CouponTemplateDTO>builder()
                        .key("description")
                        .name("说明")
                        .reader(CouponTemplate::getDescription)
                        .build()
        );
    }
}
