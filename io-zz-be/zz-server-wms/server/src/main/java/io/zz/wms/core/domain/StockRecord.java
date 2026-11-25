package io.zz.wms.core.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.InsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 出入库流水（append-only）：每次库存变动写一条，记录变动前后的台账与 LPN 数量，用于追溯与对账。
 * <p>
 * 继承 {@link InsertTenantEntity}：有 tenant_id 可独立按仓库 / SKU / LPN / 批次 / 业务类型 / 时间检索，
 * 但不设 modifier* 列，写入后不更新。流水是库存变动的唯一入口：服务层在同一事务中
 * CAS 更新 {@link Lpn}（冻结/解冻还同步 {@link StockFreeze}）后追加本记录。
 * lpn_id 指向发生变动的库存单元；location_id 为其当时所在库位（可空：在途 / 未上架），
 * target_location_id 在 LOCATION_MOVE / PUTAWAY 时填写目标库位。批次 / 效期快照写入流水，便于按批次追溯。
 * 薄单据模式下流水即单据 / 任务的执行明细：source_type / source_id / source_item_id 归属到来源对象，
 * 单据与任务不另存库存余额，执行进度按流水聚合。
 * 变动前后的数量不逐列存储，统一写入 quantity_snapshot（JSON，仅审计记录，不参与查询 / 筛选）：
 * wh.* 是仓库级汇总快照（由 LPN 聚合计算，无物理台账表），禁止用于分配 / 扣减 / 冻结判断；
 * lpn.* 是 LPN 自身三态与总量，是追溯与对账依据。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_stock_record", autoResultMap = true)
public class StockRecord extends InsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 {@link #SEQNO_SCENE} 取号 */
    public static final String SEQNO_SCENE = "WMS_STOCK_RECORD";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 流水单号：租户内唯一 */
    private String code;

    /** 仓库 wms_warehouse.id */
    private Long warehouseId;

    /** 仓库名称（写入时冗余快照） */
    private String warehouseName;

    /** 发生库位 wms_location.id（转移时为源库位）；在途 / 未上架 LPN 的业务为空，与 Lpn.location_id 一致 */
    private Long locationId;

    /** 库位编码（写入时冗余快照，无库位时为空串） */
    private String locationCode;

    /** 目标库位 wms_location.id：LOCATION_MOVE 转移目标、PUTAWAY 上架目标；其它业务为空 */
    private Long targetLocationId;

    /** 转移目标库位编码（写入时冗余快照） */
    private String targetLocationCode;

    /** 发生变动的库存单元 wms_lpn.id */
    private Long lpnId;

    /** LPN 号（写入时冗余快照） */
    private String lpnCode;

    /** 批次号（写入时冗余快照） */
    private String batchNo;

    /** 生产日期（写入时冗余快照） */
    private LocalDate productionDate;

    /** 有效期至（写入时冗余快照） */
    private LocalDate expiryDate;

    /** MDM SKU 主数据 md_sku.id */
    private Long skuId;

    /** SKU 编码（写入时冗余快照） */
    private String skuCode;

    /** SKU 名称（写入时冗余快照） */
    private String skuName;

    /** 业务类型 */
    private StockBizType bizType;

    /** 方向，由服务层按业务类型推导（盘点调整按实际差异定方向） */
    private Direction direction;

    /** 变动数量（正数，方向见 direction） */
    private BigDecimal changeQty;

    /** 来源对象类型，由 web-options 下发；系统自动流水为 SYSTEM。 */
    private SourceType sourceType;

    /** 来源对象 id（对应 sourceType 的单据 / 任务 id）；系统自动流水为空 */
    private Long sourceId;

    /** 来源单据明细行 id（inbound_item / outbound_item / transfer_item / stock_check_item）；无法归属到行时为空 */
    private Long sourceItemId;

    /**
     * 变动前后数量快照（JSON，仅审计记录，不参与任何查询 / 筛选，不建 json 索引）。
     * wh.* 仓库级聚合仅审计报表、禁止业务判断；lpn.* 为 LPN 明细真值。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private QuantitySnapshot quantitySnapshot;

    /** 关联业务单号（如采购单 / 订单号），可空 */
    private String relatedOrderNo;

    /** 冻结单 wms_stock_freeze.id：FREEZE / UNFREEZE 必填，解冻时指向原冻结单；其它业务为空 */
    private Long freezeId;

    /** 冻结单号（写入时冗余快照）：FREEZE / UNFREEZE 必填 */
    private String freezeNo;

    /** 业务原因：冻结 / 解冻原因，其它业务可空 */
    private String reason;

    /** 备注 */
    private String remark;

    /** 变动前后数量快照：JSON 内部结构，仅审计记录，不参与查询 / 筛选 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class QuantitySnapshot {
        /** 仓库级聚合快照（wh = warehouse，仅审计 / 报表，禁止业务判断） */
        private WarehouseSnapshot wh;
        /** LPN 自身数量，追溯与对账依据 */
        private LpnSnapshot lpn;
    }

    /** 仓库级聚合快照，仅审计 / 报表使用 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class WarehouseSnapshot {
        private BigDecimal availableBefore;
        private BigDecimal availableAfter;
        private BigDecimal lockedBefore;
        private BigDecimal lockedAfter;
        private BigDecimal frozenBefore;
        private BigDecimal frozenAfter;
    }

    /** LPN 级三态与总量快照 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LpnSnapshot {
        private BigDecimal availableBefore;
        private BigDecimal availableAfter;
        private BigDecimal lockedBefore;
        private BigDecimal lockedAfter;
        private BigDecimal totalBefore;
        private BigDecimal totalAfter;
        private BigDecimal frozenBefore;
        private BigDecimal frozenAfter;
    }

    /**
     * 库存变动业务类型（存枚举名）。
     * <p>
     * 实物出入库（改变 total）：PURCHASE_IN / RETURN_IN / ORDER_SHIP / TRANSFER_OUT / TRANSFER_IN；
     * 状态变更（available ↔ locked，total 不变）：ORDER_RESERVE / ORDER_RELEASE；
     * 冻结变更（available ↔ frozen，total 不变，冻结库存不可占用/出库）：FREEZE / UNFREEZE；
     * 数量校正（按差异改变 total）：ADJUST；
     * 库位间移动（total 不变，仅变更 LPN 的 location_id）：LOCATION_MOVE；
     * 上架（在途 / 未上架 LPN 落到库位，total 不变，location_id 可空、target_location_id 必填）：PUTAWAY。
     */
    @Getter
    @AllArgsConstructor
    public enum StockBizType {
        PURCHASE_IN("采购入库"),
        RETURN_IN("退货入库"),
        PUTAWAY("上架"),
        ORDER_RESERVE("订单占用"),
        ORDER_RELEASE("订单释放"),
        FREEZE("库存冻结"),
        UNFREEZE("库存解冻"),
        ORDER_SHIP("销售出库"),
        TRANSFER_OUT("调拨出库"),
        TRANSFER_IN("调拨入库"),
        ADJUST("盘点调整"),
        LOCATION_MOVE("库位转移"),
        ;

        private final String desc;
    }

    /** 流水来源对象类型（存枚举名），与 bizType / direction 同口径由 web-options 下发。 */
    @Getter
    @AllArgsConstructor
    public enum SourceType {
        INBOUND("入库单"),
        OUTBOUND("出库单"),
        TRANSFER("调拨单"),
        PICK_TASK("拣货任务"),
        CHECK_TASK("复核任务"),
        QUALITY_TASK("质检任务"),
        STOCK_CHECK("盘点单"),
        SYSTEM("系统自动"),
        ;

        private final String desc;
    }

    /** 方向：IN 实物入 / OUT 实物出 / NONE 状态或位置变更（不改变仓库级总量） */
    @Getter
    @AllArgsConstructor
    public enum Direction {
        IN("实物入库"),
        OUT("实物出库"),
        NONE("状态或位置变更"),
        ;

        private final String desc;
    }
}
