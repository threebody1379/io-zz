package io.zz.ecs.goods.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 商品 SKU（库存量单位）实体。
 * <p>
 * SKU 是按销售属性组合出的具体可售变体，归属于一个 SPU；分类 / 品牌信息从 SPU 冗余过来。
 * 销售属性取值不落本表，统一存于 {@code goods_attr_ref}（ref_type='SKU', ref_id=sku_id）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "goods_sku", autoResultMap = true)
public class Sku extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** SKU编码（唯一，新增可留空由后端生成） */
    private String code;

    /** SKU名称（含规格，如 iPhone15 黑色 256G） */
    private String name;

    /** 所属SPU ID */
    private Long spuId;

    /** 所属SPU名称（冗余） */
    private String spuName;

    /** 所属分类ID（冗余SPU） */
    private Long categoryId;

    /** 所属分类名称（冗余） */
    private String categoryName;

    /** 所属品牌ID（冗余SPU） */
    private Long brandId;

    /** 所属品牌名称（冗余） */
    private String brandName;

    /** SKU图片URL */
    private String image;

    /** 销售价（元） */
    private BigDecimal price;

    /** 市场价（元，划线价） */
    private BigDecimal marketPrice;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /**
     * 商品类型：PHYSICAL 实物 / BENEFIT 权益商品（虚拟交付）。
     * 不设 builder 默认值：null 在 upsert 中表示「编辑时不修改」，新增由 SkuServiceImpl 兜底 PHYSICAL，
     * 避免编辑请求未带 type 时把已有权益商品重置为实物。
     */
    private ProductType type;

    /**
     * 支持的履约方式（{@link DeliveryType} 枚举列表，JSON 数组按枚举 name 持久化，
     * 如 ["EXPRESS","PICKUP","VERIFY"]；与 {@code goods_attr.scopes} 的枚举数组同一处理方式）。
     * <p>
     * 空（未声明）表示按 {@link ProductType#getAvailableDeliveryTypes()} 取缺省集合，
     * 且该集合同时是显式声明的合法性白名单（见 {@link #resolveAvailableDeliveryTypes()}）。
     * 下单流程据此校验并选择每行履约方式；该字段由 SKU 显式声明，使「某 SKU 仅支持部分履约方式」成为可配置能力。
     */
    @TableField(value = "delivery_methods", typeHandler = Jackson3TypeHandler.class)
    private List<DeliveryType> deliveryMethods;

    /**
     * 交付物编码：type=BENEFIT 时为 member_benefit_rule.code（如 BRXXXXXXXX），其它类型恒为空串。
     * <p>
     * 后续券 / 会员卡等虚拟交付物复用本字段，由 {@link ProductType} 区分编码所属域，
     * 不再为每类交付物单独加外键列；统一存业务编码而非自增 ID，避免跨表 ID 冲突。
     * 一个 SKU 只绑一个交付物；下单数量 quantity=N 时按 N 份独立发放（当前为 N 条独立权益，履约阶段实现）。
     * 交付物被禁用后的引用保护本期不做，履约发放时告警即可。
     */
    private String deliverCode;

    /** 是否显式声明了可用履约方式（声明后严格按此集合校验，不再回退类型缺省） */
    public boolean hasDeliveryMethods() {
        return deliveryMethods != null && !deliveryMethods.isEmpty();
    }

    /** 显式声明的履约方式集合（去重去空，枚举专用 EnumSet，便于下单流程快速判断） */
    public Set<DeliveryType> getDeliveryMethodSet() {
        EnumSet<DeliveryType> set = EnumSet.noneOf(DeliveryType.class);
        if (deliveryMethods != null) {
            deliveryMethods.stream().filter(Objects::nonNull).forEach(set::add);
        }
        return set;
    }

    /**
     * 本 SKU 实际可用的履约方式：显式声明 deliveryMethods 优先，未声明时按商品类型取缺省集合。
     * 集合按 {@link DeliveryType} 声明顺序迭代（即缺省优先级）。
     * 命名为 resolveXxx 而非 getter，避免被 Jackson / MapStruct 当作实体属性。
     */
    public Set<DeliveryType> resolveAvailableDeliveryTypes() {
        if (hasDeliveryMethods()) {
            return getDeliveryMethodSet();
        }
        return (type != null ? type : ProductType.PHYSICAL).getAvailableDeliveryTypes();
    }

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 商品类型：实物 / 权益商品（虚拟交付）。
     * <p>
     * 是 {@code goods_sku.type} 与 {@code order_item.item_type}（下单时快照）共同的取值来源；
     * MyBatis 按枚举 name 持久化。
     * 后续券 / 会员卡等虚拟交付物继续在此扩展枚举值，编码统一放 {@link #deliverCode}，
     * 不再为每类交付物单独加外键列。
     */
    @Getter
    public enum ProductType {
        PHYSICAL("实物商品", EnumSet.of(DeliveryType.EXPRESS, DeliveryType.PICKUP, DeliveryType.VERIFY)),
        BENEFIT("权益商品", EnumSet.of(DeliveryType.VIRTUAL)),
        ;

        private final String desc;
        /**
         * 该商品类型可用的履约方式（EnumSet 按 {@link DeliveryType} 声明顺序迭代，即缺省优先级）。
         * SKU 未显式声明 deliveryMethods 时按此集合；显式声明时以此集合作为合法性白名单。
         * 商品类型 → 履约方式的映射只在此处定义，下单推导与 SKU 维护校验共同复用。
         */
        private final Set<DeliveryType> availableDeliveryTypes;

        ProductType(String desc, EnumSet<DeliveryType> availableDeliveryTypes) {
            this.desc = desc;
            this.availableDeliveryTypes = Collections.unmodifiableSet(availableDeliveryTypes);
        }

        /**
         * 是否虚拟交付商品（不发实物）：当前仅 BENEFIT；后续 COUPON / MEMBER_CARD 等在此一并扩展。
         * <p>
         * 下单推导、换货、履约兜底统一用本方法判断，禁止散落 {@code == BENEFIT} 硬编码，
         * 否则新增的虚拟交付类型会被当成实物（要求收货地址、推导成 PICKUP/EXPRESS）。
         */
        public boolean isVirtual() {
            return this == BENEFIT;
        }

        /** 该类型优先级最高的缺省履约方式（权益商品即 VIRTUAL） */
        public DeliveryType defaultDeliveryType() {
            return availableDeliveryTypes.iterator().next();
        }
    }

    /**
     * 履约方式：决定某一行 / 某一个 SKU 怎么交付。
     * <p>
     * 作为商品域的权威枚举：SKU 通过 {@code deliveryMethods} 声明其支持的履约方式，
     * 订单行据此校验与选取；{@code VIRTUAL} 只用于权益商品等虚拟交付行。
     * 原定义于 {@code Order} 内部，因「可用履约方式」本质是 SKU 的能力而迁移至此。
     */
    @Getter
    @AllArgsConstructor
    public enum DeliveryType {
        EXPRESS("快递发货"),
        PICKUP("门店自提"),
        VERIFY("到店核销"),
        VIRTUAL("虚拟发货"),
        ;

        private final String desc;
    }
}
