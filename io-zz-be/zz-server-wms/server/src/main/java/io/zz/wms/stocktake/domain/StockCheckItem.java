package io.zz.wms.stocktake.domain;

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

/**
 * 盘点明细：记录实盘数量与复盘数量，**不存账面余额快照**。
 * <p>
 * 账面数量在盘点 / 差异计算时由服务层按 LPN 实时查询，不落库；差异数量亦为派生值，不落库。
 * 差异确认审批后由服务层生成 ADJUST 流水变更库存，本行只记录盘点作业结果。
 * 从属于已隔离的父表 {@link StockCheck}，不建 tenant_id、继承 {@link UpsertEntity}；
 * 以本表为入口的查询必须先经父表确认归属。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_stock_check_item", autoResultMap = true)
public class StockCheckItem extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属盘点单 wms_stock_check.id */
    private Long checkId;

    /** 行号：单据内唯一 */
    private Integer lineNo;

    /** 盘点库位 wms_location.id，可空（按仓库 / 库区盘点时未细化） */
    private Long locationId;

    /** 库位编码（写入时冗余快照） */
    private String locationCode;

    /** 盘点 LPN wms_lpn.id，可空 */
    private Long lpnId;

    /** LPN 号（写入时冗余快照） */
    private String lpnCode;

    /** MDM SKU md_sku.id */
    private Long skuId;

    /** SKU 编码（写入时冗余快照） */
    private String skuCode;

    /** SKU 名称（写入时冗余快照） */
    private String skuName;

    /** 实盘数量（作业结果，非库存余额） */
    private BigDecimal actualQty;

    /** 复盘数量（作业结果，非库存余额） */
    private BigDecimal recheckQty;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    private Integer version;
}
