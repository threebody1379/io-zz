package io.zz.ecs.member.benefit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.ecs.member.benefit.entity.config.BirthdayGiftRuleConfig;
import io.zz.ecs.member.benefit.entity.config.DiscountRuleConfig;
import io.zz.ecs.member.benefit.entity.config.FreeShippingRuleConfig;
import io.zz.ecs.member.benefit.entity.config.IBenefitRuleConfig;
import io.zz.ecs.member.benefit.entity.config.PointMultiplierRuleConfig;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.Map;

/**
 * 会员权益规则：定义「发什么权益、怎么发、能用几次、有效多久」。
 * 规则参数随 type 而异，全部放在 config JSON 列中（见 {@link #config}），
 * 新增配置项只加配置类字段，不需要改表结构。
 * 规则本身不持有会员维度数据，实际发放给会员的权益见 {@link MemberBenefit}。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "member_benefit_rule", autoResultMap = true)
public class MemberBenefitRule extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 规则编码（唯一，新增时由后端自动生成，不允许修改） */
    private String code;

    /** 规则名称 */
    private String name;

    /** 权益类型 */
    private Type type;

    /** 发放方式 */
    private GrantType grantType;

    /** 规则说明 */
    private String description;

    /**
     * 规则配置：随 {@link #type} 而异的参数，结构由 {@link Type#getConfigClass()} 决定，入库前按类型校验。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> config;

    /** 发放后有效天数（null / 0 表示长期有效） */
    private Integer validDays;

    /** 单个权益可使用次数上限（null / 0 表示不限次数） */
    private Integer useLimit;

    /** 状态 */
    private EnableEnum status;

    /** 所属组织ID */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /** 权益发放方式。 */
    @Getter
    @AllArgsConstructor
    public enum GrantType {
        MANUAL("手动发放"),
        AUTO("系统自动发放"),
        ;
        private final String desc;
    }

    /** 权益类型。 */
    @Getter
    @AllArgsConstructor
    public enum Type {
        DISCOUNT("会员折扣", DiscountRuleConfig.class),
        FREE_SHIPPING("免运费", FreeShippingRuleConfig.class),
        POINT_MULTIPLIER("积分倍率", PointMultiplierRuleConfig.class),
        BIRTHDAY_GIFT("生日礼遇", BirthdayGiftRuleConfig.class),
        ;
        private final String desc;
        /** 该类型对应的配置类，用于 config JSON 的反序列化与校验 */
        private final Class<? extends IBenefitRuleConfig> configClass;
    }
}
