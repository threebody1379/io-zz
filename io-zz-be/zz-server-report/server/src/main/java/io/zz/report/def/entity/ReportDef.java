package io.zz.report.def.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 报表定义：一条记录 = 一个展示配置（列表 / 大屏）。
 * <p>
 * 查询数据来自 {@link ReportDataset}（独立表维护、可复用），报表本身只保存
 * 「引用哪个数据集 + 怎么展示」，不再存 DSL / SPL。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "report_def", autoResultMap = true)
public class ReportDef extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 报表编码（租户内唯一） */
    private String code;

    /** 报表名称 */
    private String name;

    /** 报表分类ID（report_category.id，分类为运行时动态维护的树形基础数据） */
    private Long categoryId;

    /** 报表模式：LIST 列表 / SCREEN 大屏 */
    private ReportMode mode;

    /**
     * 主数据集ID（report_dataset.id）：
     * 列表报表必填（唯一数据集）；大屏报表可空，数据由展示配置里各组件自行引用（可多个）。
     */
    private Long datasetId;

    /**
     * 展示配置（JSON）：
     * 列表为列配置（显示名/宽度/顺序），大屏为画布布局（组件按 datasetId 引用数据集）。
     * 后端只在执行时解析出引用到的 datasetId，其余原样透传。
     */
    private String viewConfig;

    /** 报表说明 */
    private String description;

    /** 状态：ENABLE 可执行 / DISABLE 停用 */
    private EnableEnum status;

    /** 显示顺序（升序） */
    private Integer priority;

    /**
     * 报表展示模式：数据集完全一致，仅前端呈现方式不同。
     */
    @Getter
    @AllArgsConstructor
    public enum ReportMode {
        LIST("列表"),
        SCREEN("大屏"),
        ;

        private final String desc;
    }
}
