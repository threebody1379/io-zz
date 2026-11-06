package io.zz.ecs.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.ecs.goods.entity.Sku;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 订单明细：订单行，一个订单至少一行。
 * <p>
 * 商品信息全部为下单时快照（商品改名、改价不影响历史订单）；
 * 优惠按行分摊后写入 {@link #discountAmount}，实付口径 {@link #payAmount} = amount - discountAmount。
 * <p>
 * 履约方式以行 {@link #deliveryType} 为准：同一订单允许混合（实物快递 + 虚拟发放）而不拆单，
 * 仍是一笔应付、一个支付单；主表 {@link Order#deliveryType} 只是由所有行聚合出的展示值。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "order_item", autoResultMap = true)
public class OrderItem extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属订单ID（order.id） */
    private Long orderId;

    /** 所属订单号（冗余，便于按单号直接查明细） */
    private String orderNo;

    /** 商品SKU ID（goods_sku.id；0 表示下单时商品未同步） */
    private Long skuId;

    /** 商品SPU ID（goods_spu.id；冗余，便于按商品聚合统计） */
    private Long spuId;

    /** 商品名称（下单时快照，对齐 goods_sku.name） */
    private String productName;

    /** SKU 编码（下单时快照，对齐 goods_sku.code） */
    private String skuCode;

    /** 商品图片（下单时快照） */
    private String image;

    /** 规格描述（下单时快照，如「颜色:黑;尺码:XL」） */
    private String spec;

    /** 计量单位 */
    private String unit;

    /** 单价（下单时快照） */
    private BigDecimal price;

    /** 购买数量 */
    private Integer quantity;

    /** 小计金额 = price × quantity */
    private BigDecimal amount;

    /** 分摊到本行的优惠金额 */
    private BigDecimal discountAmount;

    /** 本行实付金额 = amount - discountAmount */
    private BigDecimal payAmount;

    /** 本行已退金额 */
    private BigDecimal refundAmount;

    /** 使用开始日期（酒店入住日 / 出行日 / 门票有效期起，实物订单为空） */
    private LocalDate startDate;

    /** 使用结束日期（离店日 / 返程日 / 门票有效期止，实物订单为空） */
    private LocalDate endDate;

    /** 备注 */
    private String remark;

    /** 明细商品类型（下单时快照 SKU 类型）：PHYSICAL 实物 / BENEFIT 权益商品 */
    private Sku.ProductType itemType;

    /**
     * 交付编码：编码域由本行 {@link #deliveryType} 决定，建单时写入，履约阶段不回查 SKU 改绑。
     * <ul>
     *     <li>{@code VIRTUAL} → member_benefit_rule.code（下单时快照 goods_sku.deliver_code，
     *         quantity=N 时按 N 份独立发放）；</li>
     *     <li>{@code EXPRESS} → 物流供应商类型 name（{@code LogisticsSupplier.Type}，如 SF / MOCK），
     *         对齐 {@code tms_supplier.type}，履约建快递单时据此选供应商档案；</li>
     *     <li>{@code PICKUP} / {@code VERIFY} → 空串。</li>
     * </ul>
     * 与 {@code order_payment.channel_type} 同一范式：统一存业务编码而非自增 ID，避免跨表 ID 冲突。
     */
    private String deliverCode;

    /**
     * 本行履约方式，见 {@link Sku.DeliveryType}（行级权威口径，创建后不可变）。
     * <p>
     * 建单时由商品类型与买家选择推导：权益商品恒 {@code VIRTUAL}，实物行可取 EXPRESS / PICKUP / VERIFY；
     * 同一订单允许各行不同。收货地址、运费、履约动作与 {@link #deliverCode} 的编码域都按本字段判断，
     * 主表同名字段只作展示。
     */
    private Sku.DeliveryType deliveryType;

    /**
     * 本行履约状态：同一订单的各行独立流转，允许「虚拟商品先履约、实物后履约」等部分履约场景。
     * <p>
     * 订单主表履约态（{@link Order.Status#FULFILLING} / {@link Order.Status#SHIPPED} /
     * {@link Order.Status#COMPLETED}）由所有行聚合得出，只由 FULFILL 动作写入，不在别处直接改。
     */
    private FulfillStatus fulfillStatus;

    /**
     * 行履约状态。
     * <p>
     * 主流程：{@code PENDING → FULFILLING → COMPLETED}；虚拟商品发放即完成，
     * 可直接 {@code PENDING → COMPLETED}（故 COMPLETED 的 prev 含 PENDING）。
     * 实物「已发货 / 发放中」停留 FULFILLING，确认收货 / 核销后置 COMPLETED。
     * <p>
     * 与 {@link Order.Status} 同构：每个状态携带可到达本状态的来源集合 {@link #getPrev()}，
     * 状态变更按该集合做 CAS，禁止任意跳转；lambda 承载集合，取值时才构建。
     */
    @Getter
    @AllArgsConstructor
    public enum FulfillStatus {
        PENDING("待履约", Set::of),
        FULFILLING("履约中", () -> Set.of(PENDING)),
        COMPLETED("已履约", () -> Set.of(PENDING, FULFILLING)),
        ;

        private final String desc;

        /** 可到达本状态的来源集合（CAS 前置集合），空集表示只由建单产生 */
        @Getter(AccessLevel.NONE)
        private final Supplier<Set<FulfillStatus>> prevSupplier;

        public Set<FulfillStatus> getPrev() {
            return prevSupplier.get();
        }

        /** 是否已完成履约（终态，不再接受履约动作） */
        public boolean isFinal() {
            return this == COMPLETED;
        }
    }
}
