package io.zz.wms.core.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 库位主档：仓库下的物理存放位置，{@link Lpn} 通过 location_id 落在具体库位上。
 * <p>
 * code 在仓库内唯一、创建后不可变；warehouse_id 创建后不可修改（改仓等于搬迁库存，
 * 必须走库位转移流水），warehouse_name 为写入时快照，仅用于展示与检索。
 * zone_id 指向 {@link Zone}，其 warehouse_id 必须与本库位一致（服务层校验）；
 * zone_code / zone_name 为写入时快照。aisle / rack / level 是库位内的扁平位置描述，不做树形结构。
 * status 启停、不物理删除；每个仓库由服务层维护唯一一个 {@link LocationType#STAGING} 库位，
 * 承接尚未上架的收货库存。DISABLE 只阻止新 LPN 上架 / 入库到本库位，
 * 已在库 LPN 仍可正常出库、转移、盘点、冻结，避免库存卡死；由服务层校验。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_location", autoResultMap = true)
public class Location extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 {@link #SEQNO_SCENE} 取号 */
    public static final String SEQNO_SCENE = "WMS_LOCATION";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 库位编码：仓库内唯一，创建后不可变 */
    private String code;

    /** 库位名称 */
    private String name;

    /** 所属仓库 wms_warehouse.id，创建后不可修改 */
    private Long warehouseId;

    /** 仓库名称（写入时冗余快照） */
    private String warehouseName;

    /** 库位类型，未指定默认 NORMAL；STAGING 每仓库由服务层保证唯一 */
    private LocationType type;

    /** 所属库区 wms_zone.id，其 warehouse_id 必须与本库位的 warehouse_id 一致 */
    private Long zoneId;

    /** 库区编码（写入时冗余快照） */
    private String zoneCode;

    /** 库区名称（写入时冗余快照） */
    private String zoneName;

    /** 巷道 */
    private String aisle;

    /** 货架 */
    private String rack;

    /** 层 */
    private String level;

    /** 容量上限（件数）：NULL 或 0 表示不限制，由服务层校验入库不超容 */
    private BigDecimal capacityQty;

    /** 承重上限（kg）：NULL 或 0 表示不限制 */
    private BigDecimal capacityWeight;

    /** 容积上限（cm³，与 MDM md_material.volume 同单位）：NULL 或 0 表示不限制；已用容积由 LPN 汇总，不在主档重复维护 */
    private BigDecimal capacityVolume;

    /** 备注 */
    private String remark;

    private EnableEnum status;

    /** 乐观锁版本号 */
    private Integer version;

    /** 库位类型：由 web-options 下发，前端只做展示映射，不作为唯一真源 */
    @Getter
    @AllArgsConstructor
    public enum LocationType {
        NORMAL("普通库位"),
        STAGING("收货暂存位"),
        DEFECTIVE("不良品库位"),
        RETURN("退货库位"),
        ;

        private final String desc;
    }
}
