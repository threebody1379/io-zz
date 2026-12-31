package io.zz.report.def.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 报表数据集：一条记录 = 一份可复用的查询定义（DSL 或手写 SPL）。
 * <p>
 * 列表报表 = 数据集 + 列表展示配置；大屏的每个图表按 dataset_id 引用数据集，
 * 因此数据集独立成表，可被多个报表复用、单独维护与授权。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "report_dataset", autoResultMap = true)
public class ReportDataset extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 数据集编码（租户内唯一） */
    private String code;

    /** 数据集名称 */
    private String name;

    /** 数据集分类ID（report_category.id，复用报表分类树） */
    private Long categoryId;

    /** 数据源编码（report_datasource.code，SPL 里 connect("code") 引用） */
    private String dataSource;

    /**
     * 统一查询 DSL（JSON）：表/字段/条件/分组/排序/limit，由 ReportDslTranslator 翻译成 SPL。
     * 非空时优先于 spl 执行。
     */
    private String dsl;

    /**
     * 手写润乾 SPL：以 = 开头的表达式，或 call xxx.dfx(?,?) 形式的脚本调用。
     * 复杂 SQL 或多数据源场景使用；DSL 为空时生效。
     */
    private String spl;

    /** 查询参数定义（JSON 数组文本，描述前端查询表单；参数按 ? 顺序绑定，基础框架只透传不解析） */
    private String paramDef;

    /** 数据集说明 */
    private String description;

    /** 状态：ENABLE 可执行 / DISABLE 停用 */
    private EnableEnum status;

    /** 显示顺序（升序） */
    private Integer priority;
}
