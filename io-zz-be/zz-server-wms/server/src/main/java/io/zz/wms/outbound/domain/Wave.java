package io.zz.wms.outbound.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 波次单：出库作业的分组调度单元，把多张出库单合并为一批拣货任务。
 * <p>
 * 波次只负责调度，不持有库存、也不改库存；释放后按 {@link WaveItem} 生成 {@link PickTask}。
 * rule 为创建规则快照（JSON，非检索字段），命中的出库单落到 wave_item。
 * 状态由服务层推进：CREATED → RELEASED → PICKING → COMPLETED，异常可 CANCELLED。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_wave", autoResultMap = true)
public class Wave extends UpsertTenantEntity {

    public static final String SEQNO_SCENE = "WMS_WAVE";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 波次号：租户内唯一，创建后不可变 */
    private String code;

    /** 仓库 wms_warehouse.id */
    private Long warehouseId;

    /** 仓库名称（写入时冗余快照） */
    private String warehouseName;

    /** 波次类型：由 web-options 下发 */
    private String waveType;

    /** 单据状态：由服务层按释放 / 拣货进度推进 */
    private WaveStatus status;

    /** 创建规则快照（JSON，非检索字段，不建 json 索引） */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> rule;

    /** 波次释放时间 */
    private LocalDateTime releaseTime;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    private Integer version;

    @Getter
    @AllArgsConstructor
    public enum WaveStatus {
        CREATED("已创建"),
        RELEASED("已释放"),
        PICKING("拣货中"),
        COMPLETED("已完成"),
        CANCELLED("已取消"),
        ;

        private final String desc;
    }
}
