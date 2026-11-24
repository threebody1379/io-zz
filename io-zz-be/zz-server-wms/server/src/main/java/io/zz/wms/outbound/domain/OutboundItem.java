package io.zz.wms.outbound.domain;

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
 * 出库单明细：只记录计划行与拣货 / 复核作业结果，**不是库存余额**。
 * <p>
 * pickedQty / checkedQty 是本行累计作业进度，库存真源始终是 {@link Lpn} 与 {@link StockRecord}；
 * 实际拣出的 LPN 由拣货任务 {@link PickTask} 与流水反查，不在本行挂单个 lpn_id。
 * 禁止用这些数量做库存判断；从属于已隔离的父表 {@link OutboundOrder}，不建 tenant_id，
 * 以本表为入口的查询必须先经父表确认归属。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_outbound_item", autoResultMap = true)
public class OutboundItem extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属出库单 wms_outbound_order.id */
    private Long orderId;

    /** 行号：单据内唯一，创建后不可变 */
    private Integer lineNo;

    /** MDM SKU md_sku.id */
    private Long skuId;

    /** SKU 编码（写入时冗余快照） */
    private String skuCode;

    /** SKU 名称（写入时冗余快照） */
    private String skuName;

    /** 指定批次，可空；FEFO 拣货时为空由服务层选型 */
    private String batchNo;

    /** 指定效期，可空 */
    private LocalDate expiryDate;

    /** 计划数量 */
    private BigDecimal planQty;

    /** 累计拣出数量（作业进度，非库存余额） */
    private BigDecimal pickedQty;

    /** 累计复核通过数量（作业进度，非库存余额） */
    private BigDecimal checkedQty;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    private Integer version;
}
