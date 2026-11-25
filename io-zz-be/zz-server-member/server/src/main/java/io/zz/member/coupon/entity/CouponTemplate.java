package io.zz.member.coupon.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.member.coupon.entity.config.DiscountCouponConfig;
import io.zz.member.coupon.entity.config.FixedAmountCouponConfig;
import io.zz.member.coupon.entity.config.ICouponConfig;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 优惠券模板：定义「发什么券 / 怎么发 / 门槛 / 有效期」。
 * <p>
 * 类型专属参数放在 {@link #config} JSON 中，结构由 {@link Type#getConfigClass()} 决定；
 * 新增券类型只加配置类与枚举项，不需要改表结构。模板本身不含会员维度数据，
 * 发放给会员后的券实例见 {@link MemberCoupon}。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "member_coupon_template", autoResultMap = true)
public class CouponTemplate extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 模板编码（唯一，新增时由后端自动生成，不允许修改） */
    private String code;

    /** 模板名称 */
    private String name;

    /** 券类型 */
    private Type type;

    /** 发放方式 */
    private GrantType grantType;

    /** 模板说明 */
    private String description;

    /**
     * 类型专属配置：结构由 {@link Type#getConfigClass()} 决定，入库前按类型校验。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> config;

    /** 发行总量（0 表示不限） */
    private Integer totalCount;

    /** 已发放数量（发放时由发放入口累加，不允许直接修改） */
    private Integer issuedCount;

    /** 单个会员限领数量（0 表示不限） */
    private Integer perMemberLimit;

    /** 发放后有效天数（0 表示长期有效） */
    private Integer validDays;

    /** 可发放开始时间（null 表示不限） */
    private LocalDateTime grantStartTime;

    /** 可发放结束时间（null 表示不限） */
    private LocalDateTime grantEndTime;

    /** 状态 */
    private EnableEnum status;

    /** 所属组织ID */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /** 优惠券发放方式。 */
    @Getter
    @AllArgsConstructor
    public enum GrantType {
        MANUAL("后台发放"),
        AUTO("系统自动发放"),
        CLAIM("会员主动领取"),
        ;
        private final String desc;
    }

    /**
     * 券类型：当前只保留固定金额与折扣两种最常见的券，
     * 免运费 / 指定商品券等后续按需再加，避免规则模型过早铺开。
     */
    @Getter
    @AllArgsConstructor
    public enum Type {
        FIXED_AMOUNT("固定金额券", FixedAmountCouponConfig.class),
        DISCOUNT("折扣券", DiscountCouponConfig.class),
        ;
        private final String desc;
        /** 该类型对应的配置类，用于 config JSON 的反序列化与校验 */
        private final Class<? extends ICouponConfig> configClass;
    }
}
