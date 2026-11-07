package io.zz.ecs.wms.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 出入库流水实体（append-only）。
 * <p>
 * 每一次库存变动都写一条流水，并记录变动前后可用/锁定数量，便于追溯与对账；
 * 流水创建时驱动 wms_inventory 台账变化（见 StockRecordServiceImpl）。
 * biz_type 存枚举名（如 ORDER_RESERVE）；direction 由 bizType 对 total 的影响推导（IN/OUT/NONE）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_stock_record", autoResultMap = true)
public class StockRecord extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 流水单号（唯一） */
    private String code;

    /** 仓库ID */
    private Long warehouseId;

    /** 仓库名称（冗余） */
    private String warehouseName;

    /** 商品SKU ID */
    private Long skuId;

    /** SKU编码（冗余） */
    private String skuCode;

    /** SKU名称（冗余） */
    private String skuName;

    /** 业务类型（枚举名） */
    private StockBizType bizType;

    /** 方向：IN 实物入 / OUT 实物出 / NONE 状态变更（不影响总量） */
    private String direction;

    /** 变动数量（正数，方向见 direction） */
    private BigDecimal changeQty;

    /** 变动前可用数量 */
    private BigDecimal availableBefore;

    /** 变动后可用数量 */
    private BigDecimal availableAfter;

    /** 变动前锁定数量 */
    private BigDecimal lockedBefore;

    /** 变动后锁定数量 */
    private BigDecimal lockedAfter;

    /** 关联业务单号（如订单号） */
    private String relatedOrderNo;

    /** 备注 */
    private String remark;

    /**
     * 库存变动业务类型（存枚举名）。
     * <p>
     * 每种类型对应明确的台账影响（见 StockRecordServiceImpl 的变动计算）：
     * - 实物入/出（影响 total）：PURCHASE_IN 采购入库 / RETURN_IN 退货入库 / ORDER_SHIP 发货出库
     * - 占用/释放（available↔locked，total 不变）：ORDER_RESERVE 下单占用 / ORDER_RELEASE 取消释放
     * - 盘点调整（校正 available/total）：ADJUST
     */
    @Getter
    @AllArgsConstructor
    public static enum StockBizType {
        PURCHASE_IN("采购入库"),
        RETURN_IN("退货入库"),
        ORDER_RESERVE("下单占用"),
        ORDER_RELEASE("取消释放"),
        ORDER_SHIP("发货出库"),
        ADJUST("盘点调整");

        private final String desc;
    }
}
