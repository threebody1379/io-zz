package io.zz.report.def.dsl;

import io.zz.report.def.entity.DataSourceType;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.time.temporal.Temporal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 统一报表 DSL → 润乾 SPL 翻译器。
 * <p>
 * 生成形如 {@code =connect("数据源编码").query("select ...")} 的 SPL 语句：
 * 表名/列名只允许安全标识符，条件值按类型转义后内联（DSL 由管理员维护，仍做严格校验防注入）。
 * 列表与大屏共用同一份 DSL，仅由 report_def.mode 决定前端呈现方式。
 */
@Slf4j
@Component
public class ReportDslTranslator {

    private static final Pattern DATASOURCE_CODE = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private static final Pattern TABLE = Pattern.compile("[A-Za-z_][A-Za-z0-9_$]*(?:\\.[A-Za-z_][A-Za-z0-9_$]*)?");

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_$]*");

    /** 字段引用：column 或 alias.column */
    private static final Pattern FIELD_REF = Pattern.compile(
            "[A-Za-z_][A-Za-z0-9_$]*(?:\\.[A-Za-z_][A-Za-z0-9_$]*)?");

    private static final int MAX_FIELDS = 200;

    private static final int MAX_CONDITIONS = 100;

    private static final int MAX_IN_SIZE = 1000;

    private static final int MAX_LIMIT = 10000;

    private static final int MAX_STRING_LENGTH = 2000;

    public ReportDsl parse(String dslJson) {
        try {
            ReportDsl dsl = JsonUtil.toObject(dslJson, ReportDsl.class);
            Zssert.checkNonNull(dsl, "报表 DSL 不能为空");
            return dsl;
        } catch (RuntimeException e) {
            throw ResultCode.INVALID_PARAMS.toException("报表 DSL 解析失败: " + e.getMessage(), e);
        }
    }

    /**
     * 保存数据集时的结构校验：只校验字段/表名/操作符，不要求运行时参数已传。
     */
    public void validate(ReportDsl dsl) {
        translate(dsl, Map.of(), false);
    }

    public String translate(ReportDsl dsl, Map<String, Object> params) {
        return translate(dsl, params, true);
    }

    /**
     * 按数据源方言引用标识符后翻译为 SPL。
     * <p>
     * 表名/列名可能是 {@code order}、{@code group} 等数据库保留字，
     * MySQL 需用反引号、SQL 标准库需用双引号，否则报表执行会报 SQL 语法错误。
     */
    public String translate(ReportDsl dsl, Map<String, Object> params, String quote) {
        return translate(dsl, params, true, dialectOfQuote(quote));
    }

    /** 按数据源类型翻译，字段函数会使用该方言对应的写法 */
    public String translate(ReportDsl dsl, Map<String, Object> params, DataSourceType type) {
        return translate(dsl, params, true, dialectOf(type));
    }

    public String translate(ReportDsl dsl, Map<String, Object> params, SqlDialect dialect) {
        return translate(dsl, params, true, dialect);
    }

    /**
     * 设计器预览用 SQL：与报表执行同一套翻译逻辑，但未传值的运行参数条件直接跳过，
     * 保证参数还没配置值（或正在配置过滤条件）时也能预览数据。
     */
    public String toPreviewSql(ReportDsl dsl, Map<String, Object> params) {
        return buildSql(dsl, params, false, SqlDialect.OTHER);
    }

    public String toPreviewSql(ReportDsl dsl, Map<String, Object> params, String quote) {
        return buildSql(dsl, params, false, dialectOfQuote(quote));
    }

    /** 按数据源类型生成预览 SQL */
    public String toPreviewSql(ReportDsl dsl, Map<String, Object> params, DataSourceType type) {
        return buildSql(dsl, params, false, dialectOf(type));
    }

    /**
     * SQL 方言：既决定标识符引用符，也决定字段函数（YEAR / LENGTH / ROUND 等）的写法。
     * OTHER 为自定义驱动，无法判断方言，保持不引用并使用标准 SQL 写法。
     */
    public enum SqlDialect {
        MYSQL("`"),
        MARIADB("`"),
        CLICKHOUSE("`"),
        POSTGRESQL("\""),
        ORACLE("\""),
        SQL_SERVER("\""),
        OTHER("");

        private final String quote;

        SqlDialect(String quote) {
            this.quote = quote;
        }

        public String quote() {
            return quote;
        }
    }

    public static SqlDialect dialectOf(DataSourceType type) {
        return switch (type) {
            case MYSQL -> SqlDialect.MYSQL;
            case MARIADB -> SqlDialect.MARIADB;
            case CLICKHOUSE -> SqlDialect.CLICKHOUSE;
            case POSTGRESQL -> SqlDialect.POSTGRESQL;
            case ORACLE -> SqlDialect.ORACLE;
            case SQL_SERVER -> SqlDialect.SQL_SERVER;
            case OTHER -> SqlDialect.OTHER;
            case null -> SqlDialect.OTHER;
        };
    }

    /** 标识符引用符，供只关心引用符的调用方使用 */
    public static String quoteOf(DataSourceType type) {
        return dialectOf(type).quote();
    }

    private static SqlDialect dialectOfQuote(String quote) {
        if ("`".equals(quote)) {
            return SqlDialect.MYSQL;
        }
        return quote == null || quote.isEmpty() ? SqlDialect.OTHER : SqlDialect.POSTGRESQL;
    }

    private String translate(ReportDsl dsl, Map<String, Object> params, boolean strictParams) {
        return translate(dsl, params, strictParams, SqlDialect.OTHER);
    }

    private String translate(ReportDsl dsl, Map<String, Object> params, boolean strictParams,
                             SqlDialect dialect) {
        Zssert.checkNonNull(dsl, "报表 DSL 不能为空");
        String dataSource = requireMatch(dsl.getDataSource(), DATASOURCE_CODE, "dataSource");
        String sql = buildSql(dsl, params, strictParams, dialect);
        return "=connect(\"" + escapeSplString(dataSource) + "\").query(\"" + escapeSplString(sql) + "\")";
    }

    private String buildSql(ReportDsl dsl, Map<String, Object> params, boolean strictParams,
                            SqlDialect dialect) {
        Zssert.checkNonNull(dsl, "报表 DSL 不能为空");

        // 主表与关联表别名：字段、条件、分组、排序均可用 alias.column 引用
        Set<String> tableAliases = new HashSet<>();
        String from = buildFrom(dsl, dialect, tableAliases);

        List<ReportDsl.Field> fields = Optional.ofNullable(dsl.getFields()).orElse(List.of());
        Zssert.check(!fields.isEmpty(), ResultCode.INVALID_PARAMS, "报表 DSL 至少配置一个字段");
        Zssert.check(fields.size() <= MAX_FIELDS, ResultCode.INVALID_PARAMS,
                "报表 DSL 字段数不能超过 {}", MAX_FIELDS);

        StringBuilder sql = new StringBuilder("select ");
        Set<String> fieldAliases = new HashSet<>();
        List<String> selectItems = new ArrayList<>(fields.size());
        for (int i = 0; i < fields.size(); i++) {
            ReportDsl.Field field = fields.get(i);
            Zssert.checkNonNull(field, "fields[{}] 不能为空", i);
            String columnName = requireMatch(field.getColumn(), FIELD_REF, "fields[" + i + "].column");
            String column = renderFieldRef(columnName, field.getFn(), tableAliases,
                    "fields[" + i + "].column", dialect);
            String alias = outputAliasOf(field);
            requireMatch(alias, IDENTIFIER, "fields[" + i + "].alias");
            Zssert.check(fieldAliases.add(alias.toLowerCase(Locale.ROOT)), ResultCode.INVALID_PARAMS,
                    "报表 DSL 字段别名重复: {}", alias);

            ReportDsl.Agg agg = Optional.ofNullable(field.getAgg()).orElse(ReportDsl.Agg.NONE);
            String expression = switch (agg) {
                case NONE -> column;
                case COUNT_DISTINCT -> "count(distinct " + column + ")";
                default -> agg.name().toLowerCase(Locale.ROOT) + "(" + column + ")";
            };
            selectItems.add(expression + " as " + quote(alias, dialect.quote()));
        }
        sql.append(String.join(", ", selectItems)).append(" from ").append(from);

        Map<String, Object> safeParams = Optional.ofNullable(params).orElse(Map.of());
        String where = buildConditionGroup(dsl.getWhere(), safeParams, strictParams,
                "where", dialect, tableAliases, new int[]{0});
        if (where != null) {
            sql.append(" where ").append(where);
        }

        if (dsl.getGroupBy() != null && !dsl.getGroupBy().isEmpty()) {
            List<String> groupItems = new ArrayList<>();
            for (int i = 0; i < dsl.getGroupBy().size(); i++) {
                ReportDsl.GroupBy groupBy = dsl.getGroupBy().get(i);
                Zssert.checkNonNull(groupBy, "groupBy[{}] 不能为空", i);
                groupItems.add(renderFieldRef(groupBy.getField(), groupBy.getFn(), tableAliases,
                        "groupBy[" + i + "].field", dialect));
            }
            sql.append(" group by ").append(String.join(", ", groupItems));
        }

        String having = buildConditionGroup(dsl.getHaving(), safeParams, strictParams,
                "having", dialect, tableAliases, new int[]{0});
        if (having != null) {
            sql.append(" having ").append(having);
        }

        if (dsl.getOrderBy() != null && !dsl.getOrderBy().isEmpty()) {
            List<String> orderItems = new ArrayList<>(dsl.getOrderBy().size());
            for (int i = 0; i < dsl.getOrderBy().size(); i++) {
                ReportDsl.OrderBy orderBy = dsl.getOrderBy().get(i);
                Zssert.checkNonNull(orderBy, "orderBy[{}] 不能为空", i);
                String field = renderFieldRef(orderBy.getField(), orderBy.getFn(), tableAliases,
                        "orderBy[" + i + "].field", dialect);
                ReportDsl.Direction direction = Optional.ofNullable(orderBy.getDirection())
                        .orElse(ReportDsl.Direction.ASC);
                orderItems.add(field + " " + direction.name().toLowerCase(Locale.ROOT));
            }
            sql.append(" order by ").append(String.join(", ", orderItems));
        }

        if (dsl.getLimit() != null) {
            Zssert.check(dsl.getLimit() > 0 && dsl.getLimit() <= MAX_LIMIT, ResultCode.INVALID_PARAMS,
                    "报表 DSL limit 必须在 1~{} 之间", MAX_LIMIT);
            sql.append(" limit ").append(dsl.getLimit());
        }

        return sql.toString();
    }

    /**
     * 构建 from 子句：主表（可带别名）+ 关联表 join，并收集整条 SQL 的表别名。
     * 关联表按配置顺序生成，on 条件只能引用主表或前面已出现的别名。
     */
    private String buildFrom(ReportDsl dsl, SqlDialect dialect, Set<String> tableAliases) {
        String quote = dialect.quote();
        StringBuilder from = new StringBuilder(
                quoteRef(requireMatch(dsl.getTable(), TABLE, "table"), quote));

        String baseAlias = StringUtils.trimToNull(dsl.getAlias());
        if (baseAlias != null) {
            requireMatch(baseAlias, IDENTIFIER, "alias");
            from.append(' ').append(quote(baseAlias, quote));
            tableAliases.add(baseAlias);
        }

        List<ReportDsl.Join> joins = Optional.ofNullable(dsl.getJoins()).orElse(List.of());
        for (int i = 0; i < joins.size(); i++) {
            ReportDsl.Join join = joins.get(i);
            Zssert.checkNonNull(join, "joins[{}] 不能为空", i);
            String path = "joins[" + i + "]";

            String joinAlias = requireMatch(join.getAlias(), IDENTIFIER, path + ".alias");
            Zssert.check(tableAliases.add(joinAlias), ResultCode.INVALID_PARAMS,
                    "关联表别名重复: {}", joinAlias);

            ReportDsl.JoinType type = Optional.ofNullable(join.getType())
                    .orElse(ReportDsl.JoinType.INNER);
            from.append(' ').append(type.name().toLowerCase(Locale.ROOT)).append(" join ")
                    .append(quoteRef(requireMatch(join.getTable(), TABLE, path + ".table"), quote))
                    .append(' ').append(quote(joinAlias, quote));

            List<ReportDsl.On> onList = join.getOn();
            Zssert.check(onList != null && !onList.isEmpty(), ResultCode.INVALID_PARAMS,
                    "{} 至少配置一个关联条件", path);
            List<String> onItems = new ArrayList<>(onList.size());
            for (int j = 0; j < onList.size(); j++) {
                ReportDsl.On on = onList.get(j);
                Zssert.checkNonNull(on, path + ".on[{}] 不能为空", j);
                String onPath = path + ".on[" + j + "]";
                String left = requireMatch(on.getLeft(), FIELD_REF, onPath + ".left");
                String right = requireMatch(on.getRight(), FIELD_REF, onPath + ".right");
                checkRef(left, tableAliases, onPath + ".left");
                checkRef(right, tableAliases, onPath + ".right");
                onItems.add(quoteRef(left, quote) + " = " + quoteRef(right, quote));
            }
            from.append(" on ").append(String.join(" and ", onItems));
        }
        return from.toString();
    }

    /**
     * 带点的引用必须使用已定义的表别名；单表且未配置别名时允许裸列名。
     */
    private void checkRef(String ref, Set<String> tableAliases, String path) {
        int dot = ref.indexOf('.');
        if (dot < 0) {
            return;
        }
        String prefix = ref.substring(0, dot);
        Zssert.check(tableAliases.contains(prefix), ResultCode.INVALID_PARAMS,
                "{} 引用的表别名未定义: {}", path, prefix);
    }

    private String lastSegment(String ref) {
        int dot = ref.lastIndexOf('.');
        return dot < 0 ? ref : ref.substring(dot + 1);
    }

    /**
     * 字段输出别名：显式 alias 优先；带表别名的列默认取最后一段（别名本身不允许带点），
     * 带函数时追加函数前缀。
     * <p>
     * 执行结果也按同一个别名回填显示名，保证「表头」与数据集字段配置一致。
     */
    public static String outputAliasOf(ReportDsl.Field field) {
        String columnName = field.getColumn() == null ? "" : field.getColumn();
        int dot = columnName.lastIndexOf('.');
        String last = dot < 0 ? columnName : columnName.substring(dot + 1);
        String defaultAlias = field.getFn() == null
                ? last
                : field.getFn().name().toLowerCase(Locale.ROOT) + "_" + last;
        return StringUtils.defaultIfBlank(field.getAlias(), defaultAlias);
    }

    /** 统一构建字段表达式：校验字段引用与表别名，再按方言套一层白名单函数 */
    private String renderFieldRef(String ref, ReportDsl.Fn fn, Set<String> tableAliases,
                                  String path, SqlDialect dialect) {
        String safeRef = requireMatch(ref, FIELD_REF, path);
        checkRef(safeRef, tableAliases, path);
        String column = quoteRef(safeRef, dialect.quote());
        return fn == null ? column : renderFn(fn, column, dialect);
    }

    /** 字段函数白名单 → 各数据源方言的标准 SQL 表达式，不接受任意 SQL 片段 */
    private String renderFn(ReportDsl.Fn fn, String column, SqlDialect dialect) {
        boolean sqlServer = dialect == SqlDialect.SQL_SERVER;
        String part = fn.name().toLowerCase(Locale.ROOT);
        return switch (fn) {
            case DATE -> "cast(" + column + " as date)";
            case YEAR, MONTH, DAY, HOUR, MINUTE, SECOND -> sqlServer
                    ? "datepart(" + part + ", " + column + ")"
                    : "extract(" + part + " from " + column + ")";
            case WEEKDAY -> switch (dialect) {
                case SQL_SERVER -> "datepart(weekday, " + column + ")";
                case MYSQL, MARIADB -> "weekday(" + column + ")";
                default -> "extract(dow from " + column + ")";
            };
            case UPPER -> "upper(" + column + ")";
            case LOWER -> "lower(" + column + ")";
            case TRIM -> "trim(" + column + ")";
            case LENGTH -> sqlServer ? "len(" + column + ")" : "length(" + column + ")";
            case ABS -> "abs(" + column + ")";
            case ROUND -> sqlServer ? "round(" + column + ", 0)" : "round(" + column + ")";
            case CEIL -> sqlServer ? "ceiling(" + column + ")" : "ceil(" + column + ")";
            case FLOOR -> "floor(" + column + ")";
        };
    }

    /**
     * 递归构建条件组表达式：组内按 logic 组合，多个条件或取反时加括号保证优先级；
     * 预览时未传值的运行参数条件返回 null，由调用方跳过（空组同样返回 null）。
     */
    private String buildConditionGroup(ReportDsl.ConditionGroup group, Map<String, Object> params,
                                       boolean strictParams, String path, SqlDialect dialect,
                                       Set<String> tableAliases, int[] conditionCount) {
        List<ReportDsl.ConditionNode> nodes =
                group == null || group.getNodes() == null ? List.of() : group.getNodes();
        if (nodes.isEmpty()) {
            return null;
        }
        ReportDsl.Logic logic = Optional.ofNullable(group.getLogic()).orElse(ReportDsl.Logic.AND);
        String joiner = logic == ReportDsl.Logic.OR ? " or " : " and ";
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++) {
            ReportDsl.ConditionNode node = nodes.get(i);
            Zssert.checkNonNull(node, path + ".nodes[{}] 不能为空", i);
            String nodePath = path + ".nodes[" + i + "]";
            boolean hasFilter = node.getFilter() != null;
            boolean hasGroup = node.getGroup() != null;
            Zssert.check(hasFilter != hasGroup, ResultCode.INVALID_PARAMS,
                    "{} 必须且只能配置 filter 或 group 之一", nodePath);
            String expression = hasFilter
                    ? buildCondition(node.getFilter(), params, strictParams, nodePath,
                            dialect, tableAliases, conditionCount)
                    : buildConditionGroup(node.getGroup(), params, strictParams,
                            nodePath + ".group", dialect, tableAliases, conditionCount);
            if (expression != null) {
                parts.add(expression);
            }
        }
        if (parts.isEmpty()) {
            return null;
        }
        String joined = String.join(joiner, parts);
        if (parts.size() > 1 || group.isNegated()) {
            joined = "(" + joined + ")";
        }
        return group.isNegated() ? "not " + joined : joined;
    }

    /** 构建单条过滤条件；预览时缺少运行参数返回 null 表示跳过该条件 */
    private String buildCondition(ReportDsl.Filter filter, Map<String, Object> params,
                                  boolean strictParams, String path, SqlDialect dialect,
                                  Set<String> tableAliases, int[] conditionCount) {
        Zssert.check(++conditionCount[0] <= MAX_CONDITIONS, ResultCode.INVALID_PARAMS,
                "报表 DSL 条件数不能超过 {}", MAX_CONDITIONS);
        String fieldPath = path + ".filter";
        String field = renderFieldRef(filter.getField(), filter.getFn(), tableAliases,
                fieldPath + ".field", dialect);
        ReportDsl.Op op = Optional.ofNullable(filter.getOp()).orElse(ReportDsl.Op.EQ);
        if (op == ReportDsl.Op.IS_NULL) {
            return field + " is null";
        }
        if (op == ReportDsl.Op.IS_NOT_NULL) {
            return field + " is not null";
        }
        if (!strictParams && StringUtils.isNotBlank(filter.getParam())
                && !params.containsKey(filter.getParam().trim())) {
            // 设计器预览：参数尚未传值，该条件先不参与过滤
            return null;
        }
        Object value = resolveValue(filter, params, strictParams, fieldPath);
        if (value == null && (op == ReportDsl.Op.EQ || op == ReportDsl.Op.NE)) {
            return field + (op == ReportDsl.Op.EQ ? " is null" : " is not null");
        }
        return switch (op) {
            case IN, NOT_IN -> {
                List<?> values = asList(value, strictParams, fieldPath + " 需要数组值");
                Zssert.check(values.size() <= MAX_IN_SIZE, ResultCode.INVALID_PARAMS,
                        "{} IN 条件最多 {} 个值", fieldPath, MAX_IN_SIZE);
                if (values.isEmpty()) {
                    yield op == ReportDsl.Op.IN ? "1 = 0" : "1 = 1";
                }
                String items = values.stream().map(this::literal).collect(Collectors.joining(", "));
                yield field + (op == ReportDsl.Op.IN ? " in (" : " not in (") + items + ")";
            }
            case BETWEEN -> {
                List<?> values = asList(value, strictParams, fieldPath + " 需要 [起始值, 结束值]");
                if (values.size() != 2) {
                    Zssert.check(!strictParams, ResultCode.INVALID_PARAMS,
                            "{} BETWEEN 需要两个值", fieldPath);
                    yield field + " between null and null";
                }
                yield field + " between " + literal(values.get(0)) + " and " + literal(values.get(1));
            }
            default -> field + " " + operator(op) + " " + literal(value);
        };
    }

    private Object resolveValue(ReportDsl.Filter filter, Map<String, Object> params,
                                boolean strictParams, String path) {
        if (StringUtils.isBlank(filter.getParam())) {
            return filter.getValue();
        }
        String paramName = filter.getParam().trim();
        if (params.containsKey(paramName)) {
            return params.get(paramName);
        }
        Zssert.check(!strictParams, ResultCode.INVALID_PARAMS,
                "{} 缺少运行参数: {}", path, paramName);
        return null;
    }

    private List<?> asList(Object value, boolean strictParams, String message) {
        if (value instanceof List<?> list) {
            return list;
        }
        Zssert.check(!strictParams, ResultCode.INVALID_PARAMS, message);
        return List.of();
    }

    private String operator(ReportDsl.Op op) {
        return switch (op) {
            case EQ -> "=";
            case NE -> "<>";
            case GT -> ">";
            case GE -> ">=";
            case LT -> "<";
            case LE -> "<=";
            case LIKE -> "like";
            case NOT_LIKE -> "not like";
            default -> throw ResultCode.INVALID_PARAMS.toException("不支持的过滤操作符: " + op);
        };
    }

    /**
     * 值内联：数字/布尔原样，日期与字符串加单引号并转义，其它类型按字符串处理。
     */
    private String literal(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof Number number) {
            if (number instanceof Double d && (d.isNaN() || d.isInfinite())
                    || number instanceof Float f && (f.isNaN() || f.isInfinite())) {
                throw ResultCode.INVALID_PARAMS.toException("非法的数值: " + value);
            }
            return number.toString();
        }
        if (value instanceof Boolean bool) {
            return bool ? "true" : "false";
        }
        if (value instanceof Temporal || value instanceof Date || value instanceof Enum<?>) {
            return "'" + String.valueOf(value).replace("'", "''") + "'";
        }
        String text = String.valueOf(value);
        Zssert.check(text.length() <= MAX_STRING_LENGTH, ResultCode.INVALID_PARAMS,
                "条件值长度不能超过 {}", MAX_STRING_LENGTH);
        return "'" + text.replace("'", "''") + "'";
    }

    private String escapeSplString(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private String requireMatch(String value, Pattern pattern, String field) {
        Zssert.checkStringNotEmpty(value, field + " 不能为空");
        Zssert.check(pattern.matcher(value).matches(), ResultCode.INVALID_PARAMS,
                "{} 只允许字母、数字、下划线、$，多级表名用点分隔，不能包含空格或特殊字符: {}",
                field, value);
        return value;
    }

    /**
     * 标识符加引用：quote 为空表示不引用（仅用于结构校验等无需方言的场景）。
     */
    private String quote(String identifier, String quote) {
        return quote.isEmpty() ? identifier : quote + identifier + quote;
    }

    /**
     * 带点引用逐段加引用符，如 {@code schema.order} → {@code `schema`.`order`}、
     * {@code m.name} → {@code `m`.`name`}。
     */
    private String quoteRef(String ref, String quote) {
        if (quote.isEmpty()) {
            return ref;
        }
        return Arrays.stream(ref.split("\\."))
                .map(part -> quote + part + quote)
                .collect(Collectors.joining("."));
    }
}
