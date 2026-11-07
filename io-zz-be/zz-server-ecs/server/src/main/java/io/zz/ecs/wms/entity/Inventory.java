package io.zz.ecs.wms.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 商品库存台账实体。
 * <p>
 * 按 (仓库, SKU) 维度记录库存：availableQty 可用 / lockedQty 锁定 / totalQty 总量（=可用+锁定）；
 * 同一 (warehouseId, skuId) 唯一，名称冗余便于列表展示；safetyStock 安全库存用于缺货预警。
 * 库存数量变更走出入库流水（后续扩展），本表仅维护台账与基础字段。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_inventory", autoResultMap = true)
public class Inventory extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 库存编码（唯一） */
    private String code;

    /** 商品SKU ID */
    private Long skuId;

    /** SKU编码（冗余） */
    private String skuCode;

    /** SKU名称（冗余） */
    private String skuName;

    /** 仓库ID */
    private Long warehouseId;

    /** 仓库名称（冗余） */
    private String warehouseName;

    /** 可用数量 */
    private BigDecimal availableQty;

    /** 锁定数量 */
    private BigDecimal lockedQty;

    /** 总数量（可用 + 锁定） */
    private BigDecimal totalQty;

    /** 安全库存 */
    private BigDecimal safetyStock;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;
}
