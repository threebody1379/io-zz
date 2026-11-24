package io.zz.wms.outbound.domain;

import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.transfer.domain.TransferOrder;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.mask.MaskType;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 出库单头表：承接销售出库 / 领料出库。
 * <p>
 * 盘亏不建出库单，走盘点单 + ADJUST 流水；跨仓调拨的移出端由 {@link TransferOrder} 驱动，不建出库单。
 * 上游若已把调拨拆成出库单下发，按普通销售出库处理（source_order_no 记调拨单号），不再引入调拨出库类型。
 * 薄单据模式：本表只记单据级信息与发货信息，计划行见 {@link OutboundItem}，
 * 拣货 / 复核作业见 {@link PickTask} / {@link CheckTask}，库存扣减由 {@link StockRecord} 承载。
 * waveId 为可选波次归属（详见 {@link Wave}），不持有库存数量快照。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_outbound_order", autoResultMap = true)
public class OutboundOrder extends UpsertTenantEntity {

    public static final String SEQNO_SCENE = "WMS_OUTBOUND_ORDER";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 出库单号：租户内唯一，创建后不可变 */
    private String code;

    /** 出库类型 */
    private OutboundType outboundType;

    /** 单据状态：由服务层按分配 / 拣货 / 复核 / 发货进度推进；ALLOCATED 时写 ORDER_RESERVE 预占库存 */
    private OutboundStatus status;

    /** 出库仓库 wms_warehouse.id */
    private Long warehouseId;

    /** 仓库名称（写入时冗余快照） */
    private String warehouseName;

    /** 来源业务单号（销售订单 / 领料单 / 调拨单号等） */
    private String sourceOrderNo;

    /** 客户 / 领料部门类型：CUSTOMER 客户 / DEPARTMENT 部门 / WAREHOUSE 仓库；由 web-options 下发 */
    private String receiverType;

    /** 收货方 id（不建跨服务外键） */
    private Long receiverId;

    /** 收货方名称（写入时冗余快照） */
    private String receiverName;

    /** 关联波次 wms_wave.id，可空（未进入波次拣货时为空） */
    private Long waveId;

    /** 收货人 */
    private String consignee;

    /** 收货人电话（加密存储，只支持 = / IN 等值检索，不纳入模糊检索） */
    @EncryptField(maskType = MaskType.MOBILE)
    private String consigneePhone;

    /** 收货地址 */
    private String deliveryAddress;

    /** 计划发货时间 */
    private LocalDateTime planDate;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    private Integer version;

    @Getter
    @AllArgsConstructor
    public enum OutboundType {
        SALE("销售出库"),
        MATERIAL("领料出库"),
        ;

        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum OutboundStatus {
        CREATED("已创建"),
        ALLOCATED("已分配"),
        PICKING("拣货中"),
        CHECKED("已复核"),
        SHIPPED("已发货"),
        COMPLETED("已完成"),
        CANCELLED("已取消"),
        ;

        private final String desc;
    }
}
