package io.zz.ecs.goods.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * SPU 销售 SKU 映射：把 MDM 的物料 SKU 绑定到电商 SPU 上，单独维护销售价 / 履约策略 / 销售属性。
 *
 * <p>身份来自 {@code md_sku.id}（{@link #mdSkuId}），编码 / 名称 / 规格 / 主图是绑定时从主数据冗余的快照，
 * 便于购物车与订单快速展示；主数据字段变更不会自动回写本表。销售属性取值存于
 * {@code goods_attr_ref}（ref_type='SPU_SKU', ref_id=goods_spu_sku.id）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "goods_spu_sku", autoResultMap = true)
public class SpuSku extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属 SPU ID */
    private Long spuId;

    /** MDM SKU 身份（md_sku.id），同一 SKU 可挂到多个 SPU */
    private Long mdSkuId;

    /** MDM SKU 编码快照（非本表主键，允许重复） */
    private String mdSkuCode;

    /** MDM SKU 名称快照 */
    private String mdSkuName;

    /** MDM SKU 规格快照 */
    private String mdSkuSpec;

    /** MDM SKU 主图快照 */
    private String mdSkuImage;

    /** 销售价（元）：电商域自有口径，不使用 MDM 的静态参考价 */
    private BigDecimal price;

    /** 市场价（元，划线价） */
    private BigDecimal marketPrice;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /**
     * 商品类型：PHYSICAL 实物 / BENEFIT 权益商品（虚拟交付）。
     * 不设 builder 默认值：null 表示编辑时不修改，新增由 SPU 维护逻辑兜底 PHYSICAL。
     */
    private ProductType type;

    /**
     * 支持的履约方式（按 {@link DeliveryType} 枚举名持久化）。
     * 空表示按 {@link ProductType#getAvailableDeliveryTypes()} 取缺省；显式声明必须在类型白名单内。
     */
    @TableField(value = "delivery_methods", typeHandler = Jackson3TypeHandler.class)
    private List<DeliveryType> deliveryMethods;

    /**
     * 交付物业务编码：BENEFIT 时为 member_benefit_rule.code，其它类型恒为空串。
     * 一个销售 SKU 只绑一个交付物；quantity=N 时按 N 份独立发放。
     */
    private String deliverCode;

    /** 所属组织ID（冗余 SPU） */
    private Long orgId;

    /** 所属组织名称（冗余 SPU） */
    private String orgName;

    /** 是否显式声明了可用履约方式 */
    public boolean hasDeliveryMethods() {
        return deliveryMethods != null && !deliveryMethods.isEmpty();
    }

    /** 显式声明的履约方式集合（去重去空） */
    public Set<DeliveryType> getDeliveryMethodSet() {
        EnumSet<DeliveryType> set = EnumSet.noneOf(DeliveryType.class);
        if (deliveryMethods != null) {
            deliveryMethods.stream().filter(Objects::nonNull).forEach(set::add);
        }
        return set;
    }

    /** 实际可用的履约方式：显式声明优先，未声明时按商品类型取缺省。 */
    public Set<DeliveryType> resolveAvailableDeliveryTypes() {
        if (hasDeliveryMethods()) {
            return getDeliveryMethodSet();
        }
        return (type != null ? type : ProductType.PHYSICAL).getAvailableDeliveryTypes();
    }

    /**
     * 商品类型：实物 / 权益商品（虚拟交付）。
     * 是 {@code goods_spu_sku.type} 与 {@code order_item.item_type}（下单快照）共同的取值来源。
     */
    @Getter
    public enum ProductType {
        PHYSICAL("实物商品", EnumSet.of(DeliveryType.EXPRESS, DeliveryType.PICKUP, DeliveryType.VERIFY)),
        BENEFIT("权益商品", EnumSet.of(DeliveryType.VIRTUAL)),
        ;

        private final String desc;
        private final Set<DeliveryType> availableDeliveryTypes;

        ProductType(String desc, EnumSet<DeliveryType> availableDeliveryTypes) {
            this.desc = desc;
            this.availableDeliveryTypes = Collections.unmodifiableSet(availableDeliveryTypes);
        }

        /** 是否虚拟交付商品；新增虚拟类型时在此扩展，禁止散落 == BENEFIT 硬编码 */
        public boolean isVirtual() {
            return this == BENEFIT;
        }

        /** 该类型优先级最高的缺省履约方式 */
        public DeliveryType defaultDeliveryType() {
            return availableDeliveryTypes.iterator().next();
        }
    }

    /**
     * 履约方式：决定某一行 / 某一个销售 SKU 怎么交付。
     * 订单行据此校验与选取；{@code VIRTUAL} 只用于权益商品等虚拟交付行。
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
