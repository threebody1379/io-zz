package io.zz.ecs.member.benefit.event.inner.payload;

import io.zz.ecs.member.benefit.service.MemberBenefitService;
import io.zz.support.common.web.WebOperator;
import lombok.*;

import java.io.Serializable;

/**
 * 事件体：必须 implements Serializable，四件套注解缺一不可（反序列化依赖无参构造）。
 * 约定携带 newValue / oldValue，便于消费方做变更判断；
 * operator / scene 供日志 handler 记录操作人与业务场景。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemberBenefitUpsertedPayload implements Serializable {
    private MemberBenefitService.MemberBenefitDTO newValue;
    private MemberBenefitService.MemberBenefitDTO oldValue;
    /** 操作人（日志留痕用；未登录场景由 handler 按系统兜底） */
    private WebOperator operator;
    /** 业务场景（如「更新会员权益」） */
    private String scene;
    /**
     * 变更ID：生产端生成，供日志 handler 做 MQ 重复投递幂等。
     * <p>
     * 不用 {@code Event#getId()}：Event.id 是 final 且由构造器生成，消费端
     * {@code JsonUtil.toObject(message, Event.class)} 反序列化时可能被重建；本字段随 payload
     * 一起序列化，是普通可写字段，重复投递时值必然一致。
     */
    private String eventId;
}
