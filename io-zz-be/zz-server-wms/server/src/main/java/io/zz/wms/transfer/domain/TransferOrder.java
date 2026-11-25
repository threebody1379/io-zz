package io.zz.wms.transfer.domain;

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

import java.time.LocalDateTime;

/**
 * 调拨单：仅用于**跨仓货权转移**（含在途与双方确认）。同仓移位走 {@link StockRecord.StockBizType#LOCATION_MOVE}
 * 直接作业，不建调拨单。
 * <p>
 * 一张调拨单驱动调出仓出库与调入仓入库两端流水，不再额外生成 inbound / outbound 单据，避免货权双真源。
 * 在途库存通过 LPN.location_id = null（在途 / 未上架）表达，上架走 {@link StockRecord.StockBizType#PUTAWAY}。
 * 薄单据模式：本表只记单据级信息，计划行见 {@link TransferItem}，库存变动由流水承载。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_transfer_order", autoResultMap = true)
public class TransferOrder extends UpsertTenantEntity {

    public static final String SEQNO_SCENE = "WMS_TRANSFER_ORDER";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 调拨单号：租户内唯一，创建后不可变 */
    private String code;

    /** 调拨类型：{@link TransferType}，由 web-options 下发 */
    private TransferType transferType;

    /** 单据状态：由服务层按发运 / 在途 / 收货进度推进 */
    private TransferStatus status;

    /** 调出仓 wms_warehouse.id */
    private Long fromWarehouseId;

    /** 调出仓名称（写入时冗余快照） */
    private String fromWarehouseName;

    /** 调入仓 wms_warehouse.id */
    private Long toWarehouseId;

    /** 调入仓名称（写入时冗余快照） */
    private String toWarehouseName;

    /** 来源业务单号，可空 */
    private String sourceOrderNo;

    /** 计划发运时间 */
    private LocalDateTime planDate;

    /** 调出确认时间 */
    private LocalDateTime shipTime;

    /** 调入确认时间 */
    private LocalDateTime receiveTime;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    private Integer version;

    /** 调拨类型：跨仓 / 跨法人，由 web-options 下发，Java 侧唯一常量定义。 */
    @Getter
    @AllArgsConstructor
    public enum TransferType {
        INTER_WAREHOUSE("跨仓调拨"),
        INTER_COMPANY("跨法人调拨"),
        ;

        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum TransferStatus {
        CREATED("已创建"),
        SHIPPED("已发运"),
        IN_TRANSIT("在途中"),
        RECEIVED("已收货"),
        COMPLETED("已完成"),
        CANCELLED("已取消"),
        ;

        private final String desc;
    }
}
