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
 * 质检任务：一次质检的顶层流程载体，只记录流程状态与结论快照，不持有库存真值。
 * <p>
 * 判定不合格时由服务层调用库存引擎生成 {@link StockFreeze} 冻结单；此后的复检 / 让步接收 /
 * 挑选 / 退货 / 报废 / 返工，分别以 {@link QualityInspection}（每轮检验）与
 * {@link QualityDisposition}（处置决策与审批结果）留痕。本任务只保留当前 status、最新一轮
 * result、当前生效 freezeId 供列表检索与展示；冻结数量真值始终在 wms_stock_freeze，
 * 禁止在此重复维护。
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

    /** 流程状态：PENDING 待初检 / HOLD 不合格待处置 / DISPOSING 处置中 / CLOSED 已结案 */
    private TaskStatus status;

    /** 最新一轮检验结论快照（真值在 wms_quality_inspection.result） */
    private QualityResult result;

    /** 结案方式：status=CLOSED 时必填，真值在处置 / 检验记录 */
    private CloseType closeType;

    /** 当前检验轮次：0 未检，1 初检，2+ 复检 / 返工后复检 */
    private Integer round;

    /** 当前生效冻结单 wms_stock_freeze.id（不合格时生成；是否仍有冻结量以冻结单为准） */
    private Long freezeId;

    /** 最近一次检验人 id（冗余快照，真值在检验记录） */
    private Long inspectorId;

    /** 最近一次检验人（写入时冗余快照） */
    private String inspector;

    /** 最近一次检验时间（冗余快照） */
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

    /** 任务流程状态：与检验结论解耦，FAIL 后必须经处置才能推进到 CLOSED。 */
    @Getter
    @AllArgsConstructor
    public enum TaskStatus {
        PENDING("待初检"),
        HOLD("不合格待处置"),
        DISPOSING("处置中"),
        CLOSED("已结案"),
        ;

        private final String desc;
    }

    /** 最新一轮检验结论：PARTIAL 表示挑选 / 部分合格，剩余量继续冻结待处置。 */
    @Getter
    @AllArgsConstructor
    public enum QualityResult {
        PENDING("待检"),
        PASS("合格"),
        FAIL("不合格"),
        PARTIAL("部分合格"),
        ;

        private final String desc;
    }

    /** 结案方式：任务 CLOSED 时的最终去向，均由检验记录 + 处置记录支撑。 */
    @Getter
    @AllArgsConstructor
    public enum CloseType {
        PASS("合格放行"),
        CONCESSION("让步接收"),
        SORT("挑选后放行"),
        RETURN("退货"),
        SCRAP("报废"),
        REWORK_DONE("返工后合格"),
        ;

        private final String desc;
    }
}
