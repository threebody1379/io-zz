package io.zz.wms.stocktake.domain;

import io.zz.wms.core.domain.Lpn;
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

/**
 * 盘点单：独立作业单据，差异确认审批后自动发起 ADJUST 库存变更并写 {@link StockRecord}，
 * 不在盘点表维护库存余额。账面数量不落快照，盘点时从 {@link Lpn} 实时查询。
 * <p>
 * 盘点范围：仓库 / 库区 / 库位，scopeId 指向对应主档；静态盘点冻结范围作业，动态盘点不冻结。
 * 明细见 {@link StockCheckItem}。状态由服务层推进，复盘标记表示本单是否进入二次复盘。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_stock_check", autoResultMap = true)
public class StockCheck extends UpsertTenantEntity {

    public static final String SEQNO_SCENE = "WMS_STOCK_CHECK";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 盘点单号：租户内唯一，创建后不可变 */
    private String code;

    /** 盘点类型：DYNAMIC 动态 / STATIC 静态，由 web-options 下发 */
    private CheckType checkType;

    /** 盘点范围类型：WAREHOUSE / ZONE / LOCATION，由 web-options 下发 */
    private ScopeType scopeType;

    /** 盘点范围 id（指向对应主档），可空表示全仓 */
    private Long scopeId;

    /** 仓库 wms_warehouse.id */
    private Long warehouseId;

    /** 仓库名称（写入时冗余快照） */
    private String warehouseName;

    /** 单据状态：由服务层按盘点 / 复盘 / 确认进度推进 */
    private StockCheckStatus status;

    /** 是否已进入复盘 */
    private Boolean recheckFlag;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    private Integer version;

    /** 盘点类型：动态盘点按当前账面比对，静态盘点开账前须暂停范围内库存变动 */
    @Getter
    @AllArgsConstructor
    public enum CheckType {
        DYNAMIC("动态盘点"),
        STATIC("静态盘点"),
        ;

        private final String desc;
    }

    /** 盘点范围：scopeId 指向仓库 / 库区 / 库位主档，全仓时为空 */
    @Getter
    @AllArgsConstructor
    public enum ScopeType {
        WAREHOUSE("全仓"),
        ZONE("按库区"),
        LOCATION("按库位"),
        ;

        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum StockCheckStatus {
        CREATED("已创建"),
        COUNTING("盘点中"),
        RECOUNTING("复盘中"),
        CONFIRMED("差异已确认"),
        COMPLETED("已完成"),
        CANCELLED("已取消"),
        ;

        private final String desc;
    }
}
