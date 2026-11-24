package io.zz.wms.outbound.domain;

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

import java.math.BigDecimal;

/**
 * 复核任务：拣货完成后、发货前的作业校验（汽配场景一般必配）。
 * <p>
 * 复核通过才允许发货并生成 ORDER_SHIP 流水扣减 locked；复核不通过打回重拣。
 * 本任务只记作业结果，不持有库存余额；库存真源始终是 {@link Lpn} 与 {@link StockRecord}。
 * sourceType 区分来源：PICK_TASK 按拣货任务复核 / DIRECT 直接对出库单复核。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_check_task", autoResultMap = true)
public class CheckTask extends UpsertTenantEntity {

    public static final String SEQNO_SCENE = "WMS_CHECK_TASK";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 任务号：租户内唯一，创建后不可变 */
    private String code;

    /** 来源类型：PICK_TASK / DIRECT，由 web-options 下发 */
    private String sourceType;

    /** 来源对象 id（拣货任务 id 或出库单 id） */
    private Long sourceId;

    /** 关联出库单 wms_outbound_order.id */
    private Long outboundOrderId;

    /** 仓库 wms_warehouse.id */
    private Long warehouseId;

    /** 仓库名称（写入时冗余快照） */
    private String warehouseName;

    /** LPN wms_lpn.id */
    private Long lpnId;

    /** LPN 号（写入时冗余快照） */
    private String lpnCode;

    /** MDM SKU md_sku.id */
    private Long skuId;

    /** SKU 编码（写入时冗余快照） */
    private String skuCode;

    /** SKU 名称（写入时冗余快照） */
    private String skuName;

    /** 应复核数量 */
    private BigDecimal checkQty;

    /** 已复核数量（作业进度，非库存余额） */
    private BigDecimal checkedQty;

    /** 任务状态：由服务层按复核结果推进 */
    private CheckTaskStatus status;

    /** 复核人 id */
    private Long operatorId;

    /** 复核人（写入时冗余快照） */
    private String operator;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    private Integer version;

    @Getter
    @AllArgsConstructor
    public enum CheckTaskStatus {
        PENDING("待复核"),
        CHECKING("复核中"),
        PASSED("复核通过"),
        FAILED("复核不通过"),
        CANCELLED("已取消"),
        ;

        private final String desc;
    }
}
