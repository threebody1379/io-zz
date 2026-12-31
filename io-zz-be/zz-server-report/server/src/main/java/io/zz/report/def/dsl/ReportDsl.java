package io.zz.report.def.dsl;

import lombok.Data;

import java.util.List;

/**
 * 统一报表查询 DSL：列表与大屏共用，由 {@link ReportDslTranslator} 翻译成润乾 SPL。
 * <p>
 * 支持单表/视图查询与「主表 + 若干关联表」的 inner/left/right join；
 * where / having 使用可嵌套的条件组表达任意 AND / OR / NOT 组合；
 * 输出字段、过滤、分组、排序均可通过 {@link Fn} 白名单给字段套一层函数（如按天统计）：
 * 复杂子查询、union 等请用报表定义里的手写 SPL 模式。
 * 字段名、表名、别名只允许安全标识符；条件值全部由翻译器按类型转义，避免 SQL 注入。
 */
@Data
public class ReportDsl {

    /** 数据源编码（report_datasource.code） */
    private String dataSource;

    /** 表或视图名，允许 schema.table */
    private String table;

    /** 主表别名，空则不加别名；设置后字段可用 alias.column 引用 */
    private String alias;

    /** 关联表，按顺序 join；字段可用关联表别名引用，如 m.name */
    private List<Join> joins;

    /** 输出字段 */
    private List<Field> fields;

    /** where 条件组，组内可嵌套任意 AND/OR/NOT 组合 */
    private ConditionGroup where;

    /** group by 字段，可带字段函数 */
    private List<GroupBy> groupBy;

    /** having 条件组，字段使用 select 里的别名 */
    private ConditionGroup having;

    /** 排序 */
    private List<OrderBy> orderBy;

    /** 返回行数上限，空则只受执行层 maxRows 限制 */
    private Integer limit;

    @Data
    public static class Field {
        /** 物理列名 */
        private String column;
        /** 输出别名，空则用 column（多级列名取最后一段） */
        private String alias;
        /** 展示名（大屏指标卡/图表标题可用） */
        private String label;
        /** 聚合方式，默认 NONE */
        private Agg agg;
        /** 字段函数，在聚合之前作用于列，如 DATE 生成 cast(col as date) */
        private Fn fn;
        /** 维度/度量，供大屏选择指标卡或图表系列 */
        private FieldRole role;
    }

    /** group by 字段引用 */
    @Data
    public static class GroupBy {
        /** 列名或 select 别名 */
        private String field;
        /** 可选字段函数 */
        private Fn fn;
    }

    /** 条件组：用 logic 组合 nodes，negated 对整个组取反，可无限嵌套 */
    @Data
    public static class ConditionGroup {
        /** 组内条件的组合方式，默认 AND */
        private Logic logic;
        /** 是否对整个组取反（NOT） */
        private boolean negated;
        /** 条件项，可继续嵌套条件组 */
        private List<ConditionNode> nodes;
    }

    /** 条件项：单条过滤条件与嵌套条件组二选一 */
    @Data
    public static class ConditionNode {
        /** 单条过滤条件 */
        private Filter filter;
        /** 嵌套条件组 */
        private ConditionGroup group;
    }

    @Data
    public static class Filter {
        /** 列名（having 中为别名） */
        private String field;
        /** 操作符，默认 EQ */
        private Op op;
        /** 可选字段函数，比较前作用于 field */
        private Fn fn;
        /** 静态值；IN/BETWEEN 传数组 */
        private Object value;
        /** 运行时参数名，优先于 value，从执行请求 params 中取值 */
        private String param;
    }

    /** 条件组内的逻辑连接词 */
    public enum Logic {
        AND,
        OR,
    }

    @Data
    public static class OrderBy {
        /** 列名或 select 别名 */
        private String field;
        /** 可选字段函数 */
        private Fn fn;
        /** 方向，默认 ASC */
        private Direction direction;
    }

    @Data
    public static class Join {
        /** 关联类型，默认 INNER */
        private JoinType type;
        /** 关联表或视图名，允许 schema.table */
        private String table;
        /** 关联表别名，必填且在整条 SQL 内唯一 */
        private String alias;
        /** 关联条件，多个条件按 and 组合 */
        private List<On> on;
    }

    @Data
    public static class On {
        /** 左值，如 o.merchant_id；引用别名时必须已定义 */
        private String left;
        /** 右值，如 m.id */
        private String right;
    }

    public enum JoinType {
        INNER,
        LEFT,
        RIGHT,
    }

    public enum Agg {
        NONE,
        SUM,
        COUNT,
        COUNT_DISTINCT,
        AVG,
        MAX,
        MIN,
    }

    /**
     * 字段函数白名单：单参数、无副作用的常用函数，输出/过滤/分组/排序通用。
     * 翻译器按数据源方言渲染，DSL 中不接受任意 SQL 表达式。
     */
    public enum Fn {
        /** 取日期部分：cast(col as date) */
        DATE,
        YEAR,
        MONTH,
        DAY,
        HOUR,
        MINUTE,
        SECOND,
        WEEKDAY,
        UPPER,
        LOWER,
        TRIM,
        LENGTH,
        ABS,
        ROUND,
        CEIL,
        FLOOR,
    }

    public enum Op {
        EQ,
        NE,
        GT,
        GE,
        LT,
        LE,
        LIKE,
        NOT_LIKE,
        IN,
        NOT_IN,
        BETWEEN,
        IS_NULL,
        IS_NOT_NULL,
    }

    public enum Direction {
        ASC,
        DESC,
    }

    public enum FieldRole {
        DIMENSION,
        MEASURE,
    }
}
