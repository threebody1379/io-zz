package io.zz.wms.outbound.domain;

import io.zz.wms.core.domain.StockRecord;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 波次明细：把出库单的指定行纳入一个波次，是 {@link Wave} 与 {@link OutboundItem} 的关联行。
 * <p>
 * 只表达调度归属，不持有库存数量；实际拣货结果见 {@link PickTask} 与 {@link StockRecord}。
 * 从属于已隔离的父表 {@link Wave}，按规范不建 tenant_id、继承 {@link UpsertEntity}；
 * 以本表为入口的查询必须先经父表确认归属。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_wave_item", autoResultMap = true)
public class WaveItem extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属波次 wms_wave.id */
    private Long waveId;

    /** 纳入波次的出库单 wms_outbound_order.id */
    private Long outboundOrderId;

    /** 纳入波次的出库明细 wms_outbound_item.id */
    private Long outboundItemId;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    private Integer version;
}
