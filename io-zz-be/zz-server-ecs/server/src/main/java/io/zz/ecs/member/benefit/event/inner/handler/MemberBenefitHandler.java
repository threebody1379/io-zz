package io.zz.ecs.member.benefit.event.inner.handler;

import com.google.common.collect.MapDifference;
import io.zz.ecs.member.benefit.entity.MemberBenefit;
import io.zz.ecs.member.benefit.event.inner.MemberBenefitEventCode;
import io.zz.ecs.member.benefit.event.inner.payload.MemberBenefitUpsertedPayload;
import io.zz.ecs.member.benefit.service.MemberBenefitService;
import io.zz.ecs.member.core.entity.MemberLog;
import io.zz.ecs.member.core.service.MemberLogService;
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
 * 会员权益变更 → 会员领域通用日志（refType=BENEFIT）。
 * <p>
 * 参考 CreateStoreLogHandler：在事件 handler 内对 newValue / oldValue 做字段级 diff，
 * 用 {@link LogSummaryUtils} 的声明式 Maker 生成人类可读的变更摘要，再落到 member_log。
 * <p>
 * 幂等：MQ 可能重复投递，写入时带上 payload 中生产端生成的 eventId，
 * 由 {@code MemberLogService#record} 按 eventId 去重（member_log.event_id 唯一键兜底）。
 * 不用 {@code Event#getId()}：Event.id 是 final 字段，消费端反序列化可能被重建。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MemberBenefitHandler {
    private final EventConsumer eventConsumer;
    private final MemberLogService memberLogService;

    private List<LogSummaryUtils.Maker<MemberBenefitService.MemberBenefitDTO>> makers = List.of();

    public void onEvent(Event event, EventConsumer.Context context) {
        MemberBenefitUpsertedPayload payload = event.normalize(MemberBenefitUpsertedPayload.class);
        MemberBenefitService.MemberBenefitDTO newValue = payload.getNewValue();
        MemberBenefitService.MemberBenefitDTO oldValue = payload.getOldValue();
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
                .refType(MemberLog.RefType.BENEFIT)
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
        eventConsumer.registerHandler(MemberBenefitEventCode.MEMBER_BENEFIT_UPSERTED,
                this::onEvent, "onEvent@MemberBenefitHandler");

        makers = List.<LogSummaryUtils.Maker<MemberBenefitService.MemberBenefitDTO>>of(
                LogSummaryUtils.InsertMaker.<MemberBenefitService.MemberBenefitDTO>builder()
                        .key("id")
                        .name("会员权益")
                        .reader(MemberBenefit::getName)
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberBenefitService.MemberBenefitDTO>builder()
                        .key("name")
                        .name("名称")
                        .reader(MemberBenefit::getName)
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberBenefitService.MemberBenefitDTO>builder()
                        .key("type")
                        .name("权益类型")
                        .reader(MemberBenefit::getType)
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberBenefitService.MemberBenefitDTO>builder()
                        .key("status")
                        .name("状态")
                        .reader(e -> e.getStatus() == null ? StringUtils.EMPTY : e.getStatus().getDesc())
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberBenefitService.MemberBenefitDTO>builder()
                        .key("source")
                        .name("发放来源")
                        .reader(e -> e.getSource() == null ? StringUtils.EMPTY : e.getSource().getDesc())
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberBenefitService.MemberBenefitDTO>builder()
                        .key("sourceNo")
                        .name("来源单号")
                        .reader(MemberBenefit::getSourceNo)
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberBenefitService.MemberBenefitDTO>builder()
                        .key("totalCount")
                        .name("可使用次数")
                        .reader(e -> String.valueOf(e.getTotalCount()))
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberBenefitService.MemberBenefitDTO>builder()
                        .key("usedCount")
                        .name("已使用次数")
                        .reader(e -> String.valueOf(e.getUsedCount()))
                        .build(),
                LogSummaryUtils.CompoundMaker.<MemberBenefitService.MemberBenefitDTO>builder()
                        .keys(Set.of("effectiveTime", "expireTime", "grantTime"))
                        .name("有效期")
                        .reader(e -> String.format("%s ~ %s",
                                String.valueOf(e.getEffectiveTime()), String.valueOf(e.getExpireTime())))
                        .build(),
                LogSummaryUtils.KeyPatternMaker.<MemberBenefitService.MemberBenefitDTO>builder()
                        .keyPattern("config*")
                        .name("权益配置")
                        .reader(e -> JsonUtil.toJsonString(e.getConfig()))
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberBenefitService.MemberBenefitDTO>builder()
                        .key("summary")
                        .name("摘要")
                        .reader(MemberBenefit::getSummary)
                        .build(),
                LogSummaryUtils.SimpleMaker.<MemberBenefitService.MemberBenefitDTO>builder()
                        .key("remark")
                        .name("备注")
                        .reader(MemberBenefit::getRemark)
                        .build()
        );
    }
}
