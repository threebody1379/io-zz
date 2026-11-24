package io.zz.wms.core.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * LPN（License Plate Number）库存单元：代表仓库中一个可独立搬运的物理容器（托盘 / 周转箱 / 袋），
 * 是库存数量的唯一真源；仓库 / 库区 / SKU 维度不再维护物理台账，按需对 LPN 聚合查询。
 * <p>
 * 一个 LPN 只装一种 SKU、一个批次：批次号与有效期直接落在 LPN 上，因此同一 SKU 在仓库 / 库位上
 * 可以并存多个不同批次的 LPN，拣货按 FEFO（有效期优先）选型。本期不支持混装 LPN 与 LPN 嵌套，
 * 混装请拆成多个 LPN。写入时由服务层按物料的批次 / 效期管理特性校验 batchNo / expiryDate。
 * <p>
 * location_id 为当前所在库位，可为空表示在途 / 未上架；库区通过库位反查，不在 LPN 上冗余。
 * warehouse_id 与库位所属仓库必须一致，由服务层校验。LPN 转移只改 location_id 并写流水，不改变数量；
 * 在途 / 未上架 LPN 上架走 {@link StockRecord.StockBizType#PUTAWAY}，源库位可空、目标库位必填。
 * 冻结期间允许 LPN 转移：按库位统计当前冻结量一律以 LPN.location_id 为准，
 * {@link StockFreeze#getLocationId()} 只是冻结发生地快照，不随转移刷新。
 * code 在仓库内唯一、创建后不可变，可由外部扫码传入（因此唯一键含 warehouse_id），
 * 未传时按 {@link #SEQNO_SCENE} 发号。
 * lpnType 表示容器形态，未指定默认 PALLET；由 web-options 下发，前端只做展示映射。
 * 数量恒等式 availableQty + lockedQty + frozenQty = totalQty，由数据库 CHECK 与服务层双重保证；
 * frozenQty 由 {@link StockFreeze} 冻结单驱动，等于该 LPN 未全部释放冻结单的未释放数量之和。
 * 整 LPN 不可用时也通过一张 freezeQty = totalQty 的冻结单表达，不再另设库存状态字段。
 * 库存变动按 version CAS 更新本表，并追加 {@link StockRecord}；冻结/解冻还要同步冻结单。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_lpn", autoResultMap = true)
public class Lpn extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 {@link #SEQNO_SCENE} 取号 */
    public static final String SEQNO_SCENE = "WMS_LPN";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** LPN 号：仓库内唯一，创建后不可变；可由外部扫码传入 */
    private String code;

    /** LPN 类型（容器形态），未指定默认 PALLET；由 web-options 下发 */
    private LpnType lpnType;

    /** 所属仓库 wms_warehouse.id */
    private Long warehouseId;

    /** 仓库名称（写入时冗余快照） */
    private String warehouseName;

    /** 当前所在库位 wms_location.id；NULL 表示在途 / 未上架 */
    private Long locationId;

    /** 库位编码（写入时冗余快照） */
    private String locationCode;

    /** MDM SKU 主数据 md_sku.id */
    private Long skuId;

    /** SKU 编码（写入时冗余快照） */
    private String skuCode;

    /** SKU 名称（写入时冗余快照） */
    private String skuName;

    /** 批次号：批次管理物料必填，非批次物料为空 */
    private String batchNo;

    /** 生产日期 */
    private LocalDate productionDate;

    /** 有效期至：FEFO 拣货排序依据 */
    private LocalDate expiryDate;

    /**
     * 单件重量（kg），写入时从物料快照（md_material.weight，口径为 1 个基础计量单位的净重），
     * 用于库位承重校验；NULL 表示未维护。注意当前 md_sku 没有重量字段，SKU 继承物料的基础单位。
     * 仅适用于单规格 SKU：多规格 SKU 的重量必须按规格维护在 MDM SKU 主数据上（需先补字段），
     * LPN 维度无法表达规格差异，此时本字段不可用，仓储侧按 SKU + 规格反查。
     */
    private BigDecimal unitWeight;

    /**
     * 单件体积（cm³，与 md_material.volume 同单位），写入时从物料快照，用于库位容积校验；
     * NULL 表示未维护。与 unitWeight 同理：多规格 SKU 的体积需 MDM SKU 规格级字段承载（当前缺失），
     * 不得在 LPN 上按规格区分。
     */
    private BigDecimal unitVolume;

    /** 可用数量（可占用 / 出库） */
    private BigDecimal availableQty;

    /** 锁定数量（已占用未出库） */
    private BigDecimal lockedQty;

    /** 冻结数量：由该 LPN 的冻结单未释放数量汇总驱动，暂不可用 */
    private BigDecimal frozenQty;

    /** 总数量 = 可用 + 锁定 + 冻结 */
    private BigDecimal totalQty;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号：库存变动走 CAS */
    private Integer version;

    /** LPN 类型（容器形态）：由 web-options 下发，前端只做展示映射，不作为唯一真源 */
    @Getter
    @AllArgsConstructor
    public enum LpnType {
        PALLET("托盘"),
        CARTON("纸箱"),
        TOTE("周转箱"),
        BAG("袋"),
        EACH("单品"),
        ;

        private final String desc;
    }
}
