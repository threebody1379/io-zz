package io.zz.wms.inbound.domain;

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
 * 入库单明细：只记录计划行与收货作业结果，**不是库存余额**。
 * <p>
 * receivedQty 是本行累计实收量（作业进度），库存真源始终是 {@link Lpn} 与 {@link StockRecord}；
 * 上架完成才生成 LPN 与流水。禁止用 receivedQty 做库存分配 / 冻结 / 扣减判断，完成进度按需聚合流水。
 * 一行可能分多个 LPN 到货，LPN 绑定关系由流水反查，不在本行挂单个 lpn_id。
 * 从属于已隔离的父表 {@link InboundOrder}，按规范不建 tenant_id、继承 {@link UpsertEntity}；
 * 以本表为入口的查询必须先经父表确认归属。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_inbound_item", autoResultMap = true)
public class InboundItem extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属入库单 wms_inbound_order.id */
    private Long orderId;

    /** 行号：单据内唯一，创建后不可变 */
    private Integer lineNo;

    /** MDM SKU md_sku.id */
    private Long skuId;

    /** SKU 编码（写入时冗余快照） */
    private String skuCode;

    /** SKU 名称（写入时冗余快照） */
    private String skuName;

    /** 计划批次号，可空；实际批次以 LPN 为准 */
    private String batchNo;

    /** 计划效期，可空；实际效期以 LPN 为准 */
    private LocalDate expiryDate;

    /** 计划数量 */
    private BigDecimal planQty;

    /** 累计实收数量（作业进度，非库存余额，禁止用于库存判断） */
    private BigDecimal receivedQty;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    private Integer version;
}
