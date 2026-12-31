package io.zz.member.coupon.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 会员优惠券：按 {@link CouponTemplate} 发放给会员的券实例。
 * 发放时把模板的名称 / 类型 / 配置做快照写入本表，后续修改模板不影响已发放的券。
 * 当前一张券只核销一次，核销时写 {@link #useTime} 与 {@link #orderNo}，状态推进到 USED。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "member_coupon", autoResultMap = true)
public class MemberCoupon extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 会员ID（member.id） */
    private Long memberId;

    /** 优惠券模板ID（member_coupon_template.id） */
    private Long templateId;

    /** 券码（唯一，新增时由后端自动生成，不允许修改；可作为核销码） */
    private String code;

    /** 券名称快照（发放时取自模板） */
    private String name;

    /** 券类型快照（发放时取自模板，按枚举名入库） */
    private CouponTemplate.Type type;

    /** 券配置快照（发放时取自模板，JSON；模板后续变更不追溯） */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> config;

    /** 发放来源 */
    private Source source;

    /** 来源单号（如活动号、领取单号、订单号，便于发放幂等与追溯） */
    private String sourceNo;

    /** 券状态 */
    private Status status;

    /** 生效时间 */
    private LocalDateTime effectiveTime;

    /** 失效时间（null 表示长期有效） */
    private LocalDateTime expireTime;

    /** 发放时间 */
    private LocalDateTime grantTime;

    /** 核销时间（未使用为 null） */
    private LocalDateTime useTime;

    /** 核销关联订单号（未使用为空） */
    private String orderNo;

    /** 摘要 */
    private String summary;

    /** 备注 */
    private String remark;

    /** 所属组织ID */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /** 会员优惠券发放来源。 */
    @Getter
    @AllArgsConstructor
    public enum Source {
        MANUAL("后台发放"),
        AUTO("系统自动发放"),
        ACTIVITY("活动赠送"),
        CLAIM("会员主动领取"),
        COMPENSATE("补偿发放"),
        ;
        private final String desc;
    }

    /** 会员优惠券状态。 */
    @Getter
    @AllArgsConstructor
    public enum Status {
        AVAILABLE("可用"),
        FROZEN("已冻结"),
        USED("已使用"),
        EXPIRED("已过期"),
        CANCELED("已作废"),
        ;
        private final String desc;
    }
}
