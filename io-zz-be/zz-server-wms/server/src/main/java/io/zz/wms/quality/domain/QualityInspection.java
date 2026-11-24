package io.zz.wms.quality.domain;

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

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 质检检验记录：每一轮检验一条，**append-only**，写入后不修改（结论错了只能新增轮次）。
 * <p>
 * 初检 / 复检 / 仲裁 / 挑选 / 返工后复检统一落本表，轮次与上一轮记录共同构成可追溯的检验链；
 * 任务上的 result / inspector / inspectTime 只是本表最新一条的冗余快照。
 * 数量字段是检验作业记录（抽检量、合格量、不合格量），**不是库存余额**；
 * 库存变动一律以 stock_record(source_type=QUALITY_TASK, source_id=任务 id) 为准。
 * 从属于已隔离的父表 {@link QualityTask}，不建 tenant_id、继承 {@link InsertEntity}；
 * 以本表为入口的查询必须先经父表确认归属。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_quality_inspection", autoResultMap = true)
public class QualityInspection extends InsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属质检任务 wms_quality_task.id */
    private Long taskId;

    /** 检验轮次：1 初检，2+ 复检 / 挑选 / 返工后复检，任务内递增 */
    private Integer round;

    /** 检验类型：INITIAL / RECHECK / ARBITRATION / SORT / REWORK */
    private InspectionType type;

    /** 触发本轮检验的处置记录 wms_quality_disposition.id（初检为 null） */
    private Long dispositionId;

    /** 上一轮检验记录 id，构成检验链（初检为 null） */
    private Long predecessorId;

    /** 检验结论：PASS / FAIL / PARTIAL */
    private Result result;

    /** 送检数量 */
    private BigDecimal checkQty;

    /** 抽检数量（全检时等于 checkQty） */
    private BigDecimal sampleQty;

    /** 合格数量 */
    private BigDecimal passQty;

    /** 不合格数量 */
    private BigDecimal failQty;

    /** 本轮结束后关联 / 生效的冻结单 wms_stock_freeze.id，仅作追溯，真值在冻结单 */
    private Long freezeId;

    /** 检验依据 / 标准（写入时快照） */
    private String basis;

    /** 不良描述 */
    private String defectDesc;

    /** 检验人 id */
    private Long inspectorId;

    /** 检验人（写入时冗余快照） */
    private String inspector;

    /** 检验时间 */
    private LocalDateTime inspectTime;

    /** 备注 */
    private String remark;

    @Getter
    @AllArgsConstructor
    public enum InspectionType {
        INITIAL("初检"),
        RECHECK("复检"),
        ARBITRATION("仲裁检验"),
        SORT("挑选检验"),
        REWORK("返工后复检"),
        ;

        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum Result {
        PASS("合格"),
        FAIL("不合格"),
        PARTIAL("部分合格"),
        ;

        private final String desc;
    }
}
