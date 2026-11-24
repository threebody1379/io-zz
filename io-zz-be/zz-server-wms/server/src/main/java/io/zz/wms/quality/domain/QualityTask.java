package io.zz.wms.quality.domain;

import io.zz.wms.core.domain.StockFreeze;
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
import java.time.LocalDateTime;

/**
 * 质检任务：只承载质检流程，不持有库存真值。
 * <p>
 * 判定不合格时由服务层调用库存引擎生成 {@link StockFreeze} 冻结单；复检合格则生成 UNFREEZE 流水解冻。
 * 本任务通过 freezeId 记录当前生效的冻结单，冻结数量 / 已解冻量一律以冻结单为准，禁止在此重复维护。
 * 来源类型：INBOUND 入库质检 / IN_STOCK 在库抽检 / RETURN 退货质检，sourceId 指对应单据或 LPN。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_quality_task", autoResultMap = true)
public class QualityTask extends UpsertTenantEntity {

    public static final String SEQNO_SCENE = "WMS_QUALITY_TASK";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 任务号：租户内唯一，创建后不可变 */
    private String code;

    /** 质检来源：INBOUND / IN_STOCK / RETURN，由 web-options 下发 */
    private SourceType sourceType;

    /** 来源对象 id（入库单 id / LPN id 等） */
    private Long sourceId;

    /** 来源单号（写入时冗余快照） */
    private String sourceNo;

    /** 仓库 wms_warehouse.id */
    private Long warehouseId;

    /** 仓库名称（写入时冗余快照） */
    private String warehouseName;

    /** LPN wms_lpn.id，可空（入库质检时尚未生成 LPN） */
    private Long lpnId;

    /** LPN 号（写入时冗余快照） */
    private String lpnCode;

    /** MDM SKU md_sku.id */
    private Long skuId;

    /** SKU 编码（写入时冗余快照） */
    private String skuCode;

    /** SKU 名称（写入时冗余快照） */
    private String skuName;

    /** 待检数量 */
    private BigDecimal checkQty;

    /** 判定结果 */
    private QualityResult result;

    /** 关联冻结单 wms_stock_freeze.id（不合格时生成；复检解冻后保留以便追溯） */
    private Long freezeId;

    /** 质检人 id */
    private Long inspectorId;

    /** 质检人（写入时冗余快照） */
    private String inspector;

    /** 质检时间 */
    private LocalDateTime inspectTime;

    /** 备注 */
    private String remark;

    /** 乐观锁版本号 */
    private Integer version;

    /** 质检来源（存枚举名）；仅影响任务展示与来源追溯，不改变冻结模型的处理口径。 */
    @Getter
    @AllArgsConstructor
    public enum SourceType {
        INBOUND("入库质检"),
        IN_STOCK("在库抽检"),
        RETURN("退货质检"),
        ;

        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum QualityResult {
        PENDING("待检"),
        PASS("合格"),
        FAIL("不合格"),
        ;

        private final String desc;
    }
}
