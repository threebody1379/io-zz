package io.zz.ecs.member.benefit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.mysql.MybatisPlusConverterUtils;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 会员权益：按 {@link MemberBenefitRule} 发放给具体会员的权益实例。
 * 发放时把规则的名称 / 类型 / 配置做快照写入本表，后续修改规则不会影响已发放权益。
 * 与优惠券（member.coupon）是两个独立域，优惠券不复用本表。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "member_benefit", autoResultMap = true)
public class MemberBenefit extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 会员ID（member.id） */
    private Long memberId;

    /** 权益规则ID（member_benefit_rule.id） */
    private Long ruleId;

    /** 权益实例编码（唯一，新增时由后端自动生成，不允许修改） */
    private String code;

    /** 权益名称快照（发放时取自规则） */
    private String name;

    /** 权益类型快照（member_benefit_rule.type 的枚举名） */
    private String type;

    /** 权益配置快照（发放时取自规则，JSON） */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> config;

    /** 发放来源 */
    private Source source;

    /** 来源单号（如活动号、等级变更单号，便于发放幂等与追溯） */
    private String sourceNo;

    /** 权益状态 */
    private Status status;

    /** 可使用总次数（0 表示不限次数） */
    private Integer totalCount;

    /** 已使用次数 */
    private Integer usedCount;

    /** 生效时间 */
    private LocalDateTime effectiveTime;

    /** 失效时间（null 表示长期有效） */
    private LocalDateTime expireTime;

    /** 发放时间 */
    private LocalDateTime grantTime;

    /** 摘要 */
    private String summary;

    /** 备注 */
    private String remark;

    /** 所属组织ID */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 属性名 → 列名（仅允许本实体字段，避免任意列名拼接入 SQL）。
     */
    public static String columnOf(String property) {
        String column = MybatisPlusConverterUtils.getFieldMapping(MemberBenefit.class).get(property);
        Zssert.checkNonNull(column, "不支持置空的字段[" + property + "]");
        return column;
    }

    /** 权益发放来源。 */
    @Getter
    @AllArgsConstructor
    public enum Source {
        MANUAL("手动发放"),
        AUTO("系统自动发放"),
        ACTIVITY("活动赠送"),
        COMPENSATE("补偿发放"),
        ;
        private final String desc;
    }

    /** 权益状态。 */
    @Getter
    @AllArgsConstructor
    public enum Status {
        AVAILABLE("可用"),
        FROZEN("已冻结"),
        EXHAUSTED("次数用尽"),
        EXPIRED("已过期"),
        CANCELED("已作废"),
        ;
        private final String desc;
    }
}
