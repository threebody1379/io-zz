package io.zz.wms.core.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 库存策略：仓库 + SKU 维度的安全库存配置，是唯一属于该粒度的数据。
 * <p>
 * 库存数量不落本表：可用 / 锁定 / 冻结 / 总量以 {@link Lpn} 为唯一真源，
 * 仓库级库存按需对 LPN 聚合查询；缺货预警时把聚合结果与本表 safetyStock 比较。
 * 本表不设 code、不走发号器，自然键为 (tenant_id, warehouse_id, sku_id)。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_stock_policy", autoResultMap = true)
public class StockPolicy extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 仓库 wms_warehouse.id */
    private Long warehouseId;

    /** 仓库名称（写入时冗余快照） */
    private String warehouseName;

    /** MDM SKU 主数据 md_sku.id */
    private Long skuId;

    /** SKU 编码（写入时冗余快照） */
    private String skuCode;

    /** SKU 名称（写入时冗余快照） */
    private String skuName;

    /** 安全库存，用于缺货预警 */
    private BigDecimal safetyStock;

    /** 备注 */
    private String remark;

    /** 配置变更版本号：每次修改配置推进，供后续变更审计用；更新必须回传列表/详情拿到的值 */
    private Integer version;
}
