package io.zz.wms.core.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 库区主档：仓库下的物理分区，是 {@link Location} 的上级分组（仓库 → 库区 → 库位）。
 * <p>
 * code 在仓库内唯一、创建后不可变；warehouse_id 创建后不可修改，且必须与所属库位的
 * warehouse_id 一致，由服务层校验。库区只承载分组与展示，不持有库存数量：
 * 数量以 {@link Lpn} 为唯一真源，仓库级汇总按需聚合 LPN；按库区汇总时通过库位反查 LPN。
 * 已有关联启用库位的库区不允许删除或禁用；库区 DISABLE 后其下库位禁止新 LPN 上架 / 入库，
 * 但已有 LPN 仍可正常出库、转移、盘点，避免库存卡死。以上由服务层校验，本实体只声明数据结构。
 * version 为乐观锁，更新必须回传列表/详情拿到的值。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_zone", autoResultMap = true)
public class Zone extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 {@link #SEQNO_SCENE} 取号 */
    public static final String SEQNO_SCENE = "WMS_ZONE";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 库区编码：仓库内唯一，创建后不可变 */
    private String code;

    /** 库区名称 */
    private String name;

    /** 所属仓库 wms_warehouse.id，创建后不可修改 */
    private Long warehouseId;

    /** 仓库名称（写入时冗余快照） */
    private String warehouseName;

    /** 备注 */
    private String remark;

    private EnableEnum status;

    /** 乐观锁版本号 */
    private Integer version;
}
