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
import java.time.LocalDateTime;

/**
 * 库存冻结单：对一个 LPN 的**部分数量**发起的一笔冻结，支持同一 LPN 多笔冻结叠加。
 * <p>
 * 一张冻结单只对应一个 LPN 的一部分数量；需要冻结多个 LPN 时建多张单。整 LPN 不可用时
 * 建一张 freezeQty = totalQty 的冻结单，不另设库存状态。只允许冻结已上架 LPN（locationId 必填）。
 * 冻结单是冻结数量的真源：{@link Lpn#getFrozenQty()} 等于该 LPN 下所有未全部释放冻结单的
 * {@code freezeQty - releasedQty} 之和；仓库级冻结量按需对 LPN 聚合，无物理台账表。
 * 冻结时从 LPN.availableQty 转入 frozenQty，解冻时反向释放，均不改变 totalQty。
 * <p>
 * 部分解冻：多次释放累加到 releasedQty，全部释放后 status = RELEASED；
 * 每笔释放都写一条 {@link StockRecord.StockBizType#UNFREEZE} 流水，freezeNo 回填本单 code。
 * status 是派生字段，由服务层按 releasedQty / freezeQty 统一推进，禁止前端传入。
 * 服务层校验：0 <= releasedQty <= freezeQty，且同一 LPN 所有有效冻结之和不得超过可冻结数量
 * （已锁定 / 已冻结部分不可重复冻结）。仓库 / 库位 / SKU / 批次 / 效期为写入时快照，
 * 其中库位仅表示冻结发生地，LPN 冻结期间转移后以 LPN 当前库位为准。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_stock_freeze", autoResultMap = true)
public class StockFreeze extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 {@link #SEQNO_SCENE} 取号 */
    public static final String SEQNO_SCENE = "WMS_STOCK_FREEZE";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 冻结单号：租户内唯一，创建后不可变 */
    private String code;

    /** 被冻结的库存单元 wms_lpn.id */
    private Long lpnId;

    /** LPN 号（写入时冗余快照） */
    private String lpnCode;

    /** 仓库 wms_warehouse.id */
    private Long warehouseId;

    /** 仓库名称（写入时冗余快照） */
    private String warehouseName;

    /** 冻结时所在库位 wms_location.id，必填：冻结一定发生在某个库位；快照不跟随后续转移刷新 */
    private Long locationId;

    /** 库位编码（写入时冗余快照） */
    private String locationCode;

    /** MDM SKU 主数据 md_sku.id */
    private Long skuId;

    /** SKU 编码（写入时冗余快照） */
    private String skuCode;

    /** SKU 名称（写入时冗余快照） */
    private String skuName;

    /** 批次号（写入时冗余快照） */
    private String batchNo;

    /** 有效期至（写入时冗余快照） */
    private LocalDate expiryDate;

    /** 本单冻结数量 */
    private BigDecimal freezeQty;

    /** 已解冻数量：0 <= releasedQty <= freezeQty */
    private BigDecimal releasedQty;

    /** 冻结单状态：由 releasedQty 与 freezeQty 的关系推进，不手动指定 */
    private FreezeStatus status;

    /** 冻结原因 */
    private String reason;

    /** 关联业务单号：质检单 / 盘点单 / 工单等，不局限于订单，可空 */
    private String relatedOrderNo;

    /** 全部解冻完成时间；部分解冻时为空 */
    private LocalDateTime releaseTime;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号：部分解冻走 CAS */
    private Integer version;

    /** 冻结单状态：由已解冻数量与冻结数量的关系推进 */
    @Getter
    @AllArgsConstructor
    public enum FreezeStatus {
        FREEZING("冻结中"),
        PARTIAL_RELEASED("部分解冻"),
        RELEASED("已解冻"),
        ;

        private final String desc;
    }
}
