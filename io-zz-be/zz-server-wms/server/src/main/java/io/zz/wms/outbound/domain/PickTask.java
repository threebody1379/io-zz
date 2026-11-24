package io.zz.wms.outbound.domain;

import io.zz.wms.core.domain.StockRecord;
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

/**
 * 拣货任务：作业层执行单元（薄模型里「拣货是任务，不是单据」）。
 * <p>
 * 一条任务绑定一个库位 + 一个 LPN + 一个 SKU 的待拣数量，由波次 {@link Wave} 释放后生成，
 * 也可不依赖波次直接针对出库单生成。库存已在出库单 ALLOCATED 时通过 ORDER_RESERVE 预占
 * （available → locked，来源归属出库单），本任务只在已锁定库存上执行；拣货确认只推进任务状态与 pickedQty，
 * 不再改库存；拣货失败 / 取消写 ORDER_RELEASE 释放该任务对应锁定。
 * 复核通过发货后才走 ORDER_SHIP 扣减 locked；本任务不持有库存余额。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_pick_task", autoResultMap = true)
public class PickTask extends UpsertTenantEntity {

    public static final String SEQNO_SCENE = "WMS_PICK_TASK";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 任务号：租户内唯一，创建后不可变 */
    private String code;

    /** 来源波次 wms_wave.id，可空（直拣场景） */
    private Long waveId;

    /** 关联出库单 wms_outbound_order.id */
    private Long outboundOrderId;

    /** 关联出库明细 wms_outbound_item.id */
    private Long outboundItemId;

    /** 仓库 wms_warehouse.id */
    private Long warehouseId;

    /** 仓库名称（写入时冗余快照） */
    private String warehouseName;

    /** 拣货库位 wms_location.id */
    private Long locationId;

    /** 库位编码（写入时冗余快照） */
    private String locationCode;

    /** 拣货 LPN wms_lpn.id */
    private Long lpnId;

    /** LPN 号（写入时冗余快照） */
    private String lpnCode;

    /** MDM SKU md_sku.id */
    private Long skuId;

    /** SKU 编码（写入时冗余快照） */
    private String skuCode;

    /** SKU 名称（写入时冗余快照） */
    private String skuName;

    /** 应拣数量 */
    private BigDecimal pickQty;

    /** 已拣数量（作业进度，非库存余额） */
    private BigDecimal pickedQty;

    /** 任务状态：由服务层按拣货操作推进 */
    private PickStatus status;

    /** 拣货人 id */
    private Long operatorId;

    /** 拣货人（写入时冗余快照） */
    private String operator;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    private Integer version;

    @Getter
    @AllArgsConstructor
    public enum PickStatus {
        PENDING("待拣"),
        PICKING("拣货中"),
        PICKED("已拣"),
        CANCELLED("已取消"),
        ;

        private final String desc;
    }
}
