package io.zz.wms.transfer.domain;

import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.StockRecord;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 调拨明细：只记录计划行与发运 / 收货作业结果，**不是库存余额**。
 * <p>
 * shippedQty / receivedQty 为作业进度，库存真源始终是 {@link Lpn} 与 {@link StockRecord}；
 * 实际在途 LPN 由流水反查。禁止用于库存判断；从属于已隔离的父表 {@link TransferOrder}，
 * 不建 tenant_id，以本表为入口的查询必须先经父表确认归属。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_transfer_item", autoResultMap = true)
public class TransferItem extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属调拨单 wms_transfer_order.id */
    private Long orderId;

    /** 行号：单据内唯一，创建后不可变 */
    private Integer lineNo;

    /** MDM SKU md_sku.id */
    private Long skuId;

    /** SKU 编码（写入时冗余快照） */
    private String skuCode;

    /** SKU 名称（写入时冗余快照） */
    private String skuName;

    /** 批次号，可空 */
    private String batchNo;

    /** 效期，可空 */
    private LocalDate expiryDate;

    /** 计划调拨数量 */
    private BigDecimal planQty;

    /** 累计实发数量（作业进度，非库存余额） */
    private BigDecimal shippedQty;

    /** 累计实收数量（作业进度，非库存余额） */
    private BigDecimal receivedQty;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    private Integer version;
}
