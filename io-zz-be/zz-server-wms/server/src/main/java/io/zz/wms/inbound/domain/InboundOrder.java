package io.zz.wms.inbound.domain;

import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.transfer.domain.TransferOrder;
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
 * 入库单头表：承接采购入库 / 退供入库 / 客户退货入库。
 * <p>
 * 盘盈不建入库单，走盘点单 + ADJUST 流水；跨仓调拨的移入端由 {@link TransferOrder} 驱动，不建入库单。
 * 上游若已把调拨拆成入库单下发，按普通采购入库处理（source_order_no 记调拨单号），不再引入调拨入库类型。
 * 薄单据模式：本表只记单据级信息；计划行见 {@link InboundItem}，实收 / 上架结果由 {@link StockRecord} 承载，
 * 本表不存库存数量快照。状态由服务层按收货与上架进度推进。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_inbound_order", autoResultMap = true)
public class InboundOrder extends UpsertTenantEntity {

    public static final String SEQNO_SCENE = "WMS_INBOUND_ORDER";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 入库单号：租户内唯一，创建后不可变 */
    private String code;

    /** 入库类型 */
    private InboundType inboundType;

    /** 单据状态：由服务层按收货 / 上架进度推进 */
    private InboundStatus status;

    /** 目标仓库 wms_warehouse.id */
    private Long warehouseId;

    /** 仓库名称（写入时冗余快照） */
    private String warehouseName;

    /** 来源单据类型：与 sourceOrderNo 配套，说明来源单号属于哪种业务单据 */
    private SourceOrderType sourceOrderType;

    /** 来源业务单号（采购单 / 退货单 / 调拨单号等） */
    private String sourceOrderNo;

    /** 往来方类型：由 web-options 下发 */
    private PartnerType partnerType;

    /** 往来方 id（不建跨服务外键） */
    private Long partnerId;

    /** 往来方名称（写入时冗余快照） */
    private String partnerName;

    /** 计划到货时间 */
    private LocalDateTime planDate;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    private Integer version;

    @Getter
    @AllArgsConstructor
    public enum InboundType {
        PURCHASE("采购入库"),
        RETURN_SUPPLIER("退供入库"),
        RETURN_CUSTOMER("客户退货入库"),
        ;

        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum InboundStatus {
        CREATED("已创建"),
        ARRIVED("已到货"),
        RECEIVING("收货中"),
        COMPLETED("已完成"),
        CANCELLED("已取消"),
        ;

        private final String desc;
    }

    /** 来源单据类型：sourceOrderNo 的业务类型，跨仓调拨移入端由 transfer_order 驱动时不建入库单。 */
    @Getter
    @AllArgsConstructor
    public enum SourceOrderType {
        PURCHASE_ORDER("采购单"),
        RETURN_ORDER("退货单"),
        TRANSFER_ORDER("调拨单"),
        OTHER("其他"),
        ;

        private final String desc;
    }

    /** 往来方类型：与 inboundType 对齐，SUPPLIER 供应商 / CUSTOMER 客户 / WAREHOUSE 仓库。 */
    @Getter
    @AllArgsConstructor
    public enum PartnerType {
        SUPPLIER("供应商"),
        CUSTOMER("客户"),
        WAREHOUSE("仓库"),
        ;

        private final String desc;
    }
}
