package io.zz.wms.core.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.InsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * WMS 通用变更日志（append-only）：主数据 / 单据 / 任务每次发生实际字段变更追加一条，
 * 保存人类可读摘要与变更前后快照，参考 {@code io.zz.mdm.foundation.entity.Log}。
 * <p>
 * 只记字段级变更；库存数量变动由 {@link StockRecord} 承载，不重复记入本表。明细行的变更归到父单据
 * （refType 取父单据类型，refId 取父单据 id），不单列明细类型。状态推进（含取消）记 UPDATE，在摘要中写明。
 * <p>
 * 无 tenant_id，靠 refType + refId 间接隔离；查询接口必须先经主表校验归属，禁止直接以本表为入口查询。
 * 快照与摘要中的敏感字段（warehouse.contact_phone / outbound_order.consignee_phone）
 * 必须先按 MaskType.MOBILE 掩码再序列化；无 modifier* 列。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_log", autoResultMap = true)
public class Log extends InsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 归属对象类型 */
    private RefType refType;

    /** 归属对象 id（对应 refType 的主表 id；明细行变更记父单据 id） */
    private Long refId;

    /** 变更动作：CREATE / UPDATE（状态推进含取消均记 UPDATE，摘要中写明） */
    private String action;

    /** 变更摘要（人类可读，敏感字段已掩码） */
    private String summary;

    /** 变更前快照（JSON，敏感字段已掩码；创建时为空） */
    private String oldValue;

    /** 变更后快照（JSON，敏感字段已掩码） */
    private String newValue;

    @Getter
    @AllArgsConstructor
    public enum RefType {
        WAREHOUSE("仓库"),
        ZONE("库区"),
        LOCATION("库位"),
        LPN("库存单元"),
        STOCK_POLICY("库存策略"),
        STOCK_FREEZE("冻结单"),
        INBOUND_ORDER("入库单"),
        OUTBOUND_ORDER("出库单"),
        TRANSFER_ORDER("调拨单"),
        WAVE("波次"),
        PICK_TASK("拣货任务"),
        CHECK_TASK("复核任务"),
        QUALITY_TASK("质检任务"),
        STOCK_CHECK("盘点单"),
        ;

        private final String desc;
    }
}
