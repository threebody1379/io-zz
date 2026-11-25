package io.zz.ecs.cart.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.ecs.goods.entity.SpuSku;
import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 购物车明细：按「会员 + 门店」聚合的选购暂存，是下单的唯一来源。
 * <p>
 * 预结算（{@code /cart/settle}）与下单（order {@code /process} action=CREATE 传 cartItemIds）复用同一套计算：
 * SKU 快照 + 按 SKU 可用履约方式解析行履约类型 + 运费占位 0 + 优惠透传；
 * 下单成功后清空对应购物车项。
 * <p>
 * 勾选（selected）用特性位表达，结算 / 下单只处理已勾选项；行履约方式可单行覆盖，空表示按下单时推导。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "cart_item", autoResultMap = true)
public class CartItem extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 会员ID（member.id） */
    private Long memberId;

    /** 门店ID（merchant_store.id；租户隔离由 tenant_id 独立承担，不能用门店ID覆写） */
    private Long storeId;

    /** 商品SKU ID（goods_sku.id） */
    private Long skuId;

    /** 购买数量 */
    private Integer quantity;

    /**
     * 本行履约方式覆盖（可选）：空表示按下单 / 预结算时按 SKU 可用方式与收货地址推导。
     * 与 order_item.delivery_type 同一枚举 name 持久化（EXPRESS/PICKUP/VERIFY/VIRTUAL）。
     */
    private SpuSku.DeliveryType deliveryType;

    /**
     * 本行承运商覆盖（可选）：空表示按下单 / 预结算时按启用且已装配的供应商档案解析。
     * 与 order_item.deliver_code 同一枚举 name 持久化（SF/MOCK），仅快递发货行生效。
     */
    private LogisticsSupplier.Type supplierType;

    /** 行备注 */
    private String remark;

    /**
     * 特性位：不另加 boolean 列，统一用 feature + BitMask。
     * mask 从 1L << 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        SELECTED(1L << 0, "已勾选"),
        ;

        private final long mask;
        private final String desc;
    }
}
