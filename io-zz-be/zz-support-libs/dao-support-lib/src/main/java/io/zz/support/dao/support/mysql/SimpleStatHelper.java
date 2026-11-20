package io.zz.support.dao.support.mysql;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.annotation.JsonCreator;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.ResolvableType;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 简单统计helper：在调用方给定的 QueryWrapper 条件之上，按 {@link StatReq} 指定的字段/统计方式做聚合。
 *
 * <pre>
 * // 不分组：返回一行，key 为统计别名
 * StatReq req = StatReq.builder()
 *         .items(List.of(
 *                 StatReqItem.builder().field("id").statType(StatType.COUNT).distinct(true).build(),
 *                 StatReqItem.builder().field("amount").statType(StatType.SUM).alias("totalAmount").build()))
 *         .build();
 * Map&lt;String, Object&gt; stat = SimpleStatHelper.simpleStat(Account.class, accountMapper, wrapper, req);
 *
 * // 分组：返回多行，每行 = 分组字段 + 统计值；groupByFields 支持自定义函数
 * StatReq groupReq = StatReq.builder()
 *         .items(List.of(StatReqItem.builder().field("id").statType(StatType.COUNT).build()))
 *         .groupByFields(List.of(GroupField.of("status"),
 *                 GroupField.builder().field("createTime").function("date").alias("day").build()))
 *         .build();
 * List&lt;Map&lt;String, Object&gt;&gt; rows = SimpleStatHelper.simpleStatGroup(Account.class, accountMapper, wrapper, groupReq);
 *
 * // 统一入口：按 groupByFields 是否为空自动选择上面两种，统一返回列表
 * List&lt;Map&lt;String, Object&gt;&gt; stat = SimpleStatHelper.stat(Account.class, accountMapper, wrapper, req);
 *
 * // 自定义函数：function 传函数名（date(`create_time`)）或带 %s 占位符的模板（ifnull(`amount`,0)）
 * StatReq customReq = StatReq.builder()
 *         .items(List.of(
 *                 StatReqItem.builder().field("createTime").statType(StatType.ADHOC).function("date").build(),
 *                 StatReqItem.builder().field("amount").statType(StatType.SUM).function("ifnull(%s,0)").build()))
 *         .build();
 * </pre>
 *
 * 字段统一按实体驼峰属性传入（内部转为数据库列名，也允许直接传列名）；别名默认 {@code 统计方式_字段}，如 {@code count_id}。
 * 自定义函数只支持「函数名」或「含一个 %s 占位符的模板」两种形式（占位符替换成列名），其它字符一律拒绝，防 SQL 注入。
 */
public class SimpleStatHelper {

    private static final Pattern FIELD_PATTERN = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");
    private static final Pattern ALIAS_PATTERN = Pattern.compile("^\\w+$");
    /** 自定义函数名，如 date、upper */
    private static final Pattern FUNCTION_PATTERN = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");
    /** 自定义函数模板（必须含且仅含一个 %s 占位符），如 ifnull(%s,0)、date_format(%s,'%Y-%m') */
    private static final Pattern FUNCTION_TEMPLATE_PATTERN = Pattern.compile("^[A-Za-z0-9_(),.'%:/\\-\\s]*$");
    private static final String COLUMN_PLACEHOLDER = "%s";
    private static final String ALIAS_FALLBACK = "value";
    private static final String ALL_FIELD = "*";
    private static final String DEFAULT_SEPARATOR = ",";
    private static final int DEFAULT_GROUP_LIMIT = 1000;
    private static final String AS_FORMAT = "%s AS `%s`";
    private static final String DISTINCT = "distinct ";

    /**
     * 统一入口：{@link StatReq#getGroupByFields()} 为空走 {@link #simpleStat}，否则走 {@link #simpleStatGroup}
     *
     * @return 统计结果行，不分组时最多一行（无数据为空列表），分组时每行 = 分组字段 + 统计值
     */
    public static <T> List<Map<String, Object>> stat(BaseMapper<T> mapper, QueryWrapper<T> wrapper, StatReq statReq) {
        return stat(null, mapper, wrapper, statReq);
    }

    /**
     * 统一入口：{@link StatReq#getGroupByFields()} 为空走 {@link #simpleStat}，否则走 {@link #simpleStatGroup}
     *
     * @param entityClass 实体类型，用于把驼峰属性转成数据库列名；传 null 时自动推断（wrapper 实体 -&gt; mapper 泛型）
     * @return 统计结果行，不分组时最多一行（无数据为空列表），分组时每行 = 分组字段 + 统计值
     */
    public static <T> List<Map<String, Object>> stat(Class<T> entityClass, BaseMapper<T> mapper,
                                                     QueryWrapper<T> wrapper, StatReq statReq) {
        Zssert.checkNonNull(statReq, ResultCode.INVALID_PARAMS, "statReq不能为空");
        if (CollectionUtils.isEmpty(statReq.getGroupByFields())) {
            Map<String, Object> row = simpleStat(entityClass, mapper, wrapper, statReq);
            return row.isEmpty() ? List.of() : List.of(row);
        }
        return simpleStatGroup(entityClass, mapper, wrapper, statReq);
    }

    /**
     * 不分组统计，返回一行结果：key 为统计别名，value 为统计值
     */
    public static <T> Map<String, Object> simpleStat(BaseMapper<T> mapper, QueryWrapper<T> wrapper, StatReq statReq) {
        return simpleStat(null, mapper, wrapper, statReq);
    }

    /**
     * 不分组统计，返回一行结果：key 为统计别名，value 为统计值
     *
     * @param entityClass 实体类型，用于把驼峰属性转成数据库列名；传 null 时自动推断（wrapper 实体 -&gt; mapper 泛型）
     */
    public static <T> Map<String, Object> simpleStat(Class<T> entityClass, BaseMapper<T> mapper,
                                                     QueryWrapper<T> wrapper, StatReq statReq) {
        Zssert.checkNonNull(statReq, ResultCode.INVALID_PARAMS, "statReq不能为空");
        Zssert.check(CollectionUtils.isEmpty(statReq.getGroupByFields()), ResultCode.INVALID_PARAMS,
                "simpleStat不支持分组统计，请使用simpleStatGroup");

        List<Map<String, Object>> rows = doStat(entityClass, mapper, wrapper, statReq);
        return rows.isEmpty() ? Collections.emptyMap() : rows.getFirst();
    }

    /**
     * 分组统计，返回多行结果：每行 = 分组字段 + 统计值
     */
    public static <T> List<Map<String, Object>> simpleStatGroup(BaseMapper<T> mapper, QueryWrapper<T> wrapper,
                                                                StatReq statReq) {
        return simpleStatGroup(null, mapper, wrapper, statReq);
    }

    /**
     * 分组统计，返回多行结果：每行 = 分组字段 + 统计值
     *
     * @param entityClass 实体类型，用于把驼峰属性转成数据库列名；传 null 时自动推断（wrapper 实体 -&gt; mapper 泛型）
     */
    public static <T> List<Map<String, Object>> simpleStatGroup(Class<T> entityClass, BaseMapper<T> mapper,
                                                                QueryWrapper<T> wrapper, StatReq statReq) {
        Zssert.checkNonNull(statReq, ResultCode.INVALID_PARAMS, "statReq不能为空");
        Zssert.check(!CollectionUtils.isEmpty(statReq.getGroupByFields()), ResultCode.INVALID_PARAMS,
                "分组统计groupByFields不能为空");

        return doStat(entityClass, mapper, wrapper, statReq);
    }

    private static <T> List<Map<String, Object>> doStat(Class<T> entityClass, BaseMapper<T> mapper,
                                                        QueryWrapper<T> wrapper, StatReq statReq) {
        Zssert.checkNonNull(mapper, ResultCode.INVALID_PARAMS, "mapper不能为空");
        Zssert.checkNonNull(wrapper, ResultCode.INVALID_PARAMS, "queryWrapper不能为空");
        Zssert.checkNotEmpty(statReq.getItems(), ResultCode.INVALID_PARAMS, "统计项items不能为空");

        List<String> aliases = assembleStatWrapper(resolveEntityClass(entityClass, mapper, wrapper), wrapper, statReq);
        return mapper.selectMaps(wrapper).stream().map(row -> normalize(row, aliases)).toList();
    }

    /**
     * 在调用方的 wrapper 上追加统计列与分组条件，返回统计结果的key顺序
     */
    static <T> List<String> assembleStatWrapper(Class<T> entityClass, QueryWrapper<T> wrapper, StatReq statReq) {
        Map<String, String> fieldColumnMap = fieldColumnMap(entityClass);
        List<GroupField> groupByFields = Optional.ofNullable(statReq.getGroupByFields()).orElse(List.of());
        List<String> aliases = new ArrayList<>();
        List<String> selects = new ArrayList<>();

        // 分组字段同时作为返回列，别名默认使用字段名（带函数时为 函数_字段）
        if (!groupByFields.isEmpty()) {
            List<String> groupColumns = new ArrayList<>();
            groupByFields.forEach(groupField -> {
                Zssert.checkNonNull(groupField, ResultCode.INVALID_PARAMS, "分组字段不能为空");
                String expression = applyFunction(groupField.getFunction(),
                        toColumn(groupField.getField(), fieldColumnMap));
                groupColumns.add(expression);
                String alias = groupAlias(groupField, aliases);
                aliases.add(alias);
                selects.add(String.format(AS_FORMAT, expression, alias));
            });
            wrapper.groupBy(groupColumns);
        }

        statReq.getItems().forEach(item -> {
            String alias = alias(item, aliases);
            aliases.add(alias);
            selects.add(String.format(AS_FORMAT, statExpression(item, fieldColumnMap), alias));
        });

        wrapper.select(selects);
        if (!groupByFields.isEmpty()) {
            // 分组结果集可能很大，默认兜底 limit，注意会覆盖 wrapper 上的 last
            int limit = statReq.getLimit() == null ? DEFAULT_GROUP_LIMIT : statReq.getLimit();
            if (limit > 0) {
                wrapper.last("limit " + limit);
            }
        }

        return aliases;
    }

    private static String statExpression(StatReqItem item, Map<String, String> fieldColumnMap) {
        Zssert.checkNonNull(item, ResultCode.INVALID_PARAMS, "统计项不能为空");
        Zssert.checkNonNull(item.getStatType(), ResultCode.INVALID_PARAMS, "统计方式不能为空");

        boolean distinct = BooleanUtils.isTrue(item.getDistinct());
        boolean allField = StringUtils.isBlank(item.getField()) || ALL_FIELD.equals(item.getField());
        if (allField) {
            Zssert.check(item.getStatType() == StatType.COUNT && !distinct, ResultCode.INVALID_PARAMS,
                    "只有count支持统计全部(*)，且不支持去重");
            return "count(*)";
        }

        String column = toColumn(item.getField(), fieldColumnMap);
        // 自定义函数先套在列上，再交给统计函数，如 sum(ifnull(`amount`,0))
        String target = applyFunction(item.getFunction(), column);
        if (item.getStatType() == StatType.ADHOC) {
            Zssert.check(StringUtils.isNotBlank(item.getFunction()), ResultCode.INVALID_PARAMS,
                    "ADHOC统计必须传自定义函数function");
            Zssert.check(!distinct, ResultCode.INVALID_PARAMS, "ADHOC统计不支持去重");
            return target;
        }

        if (item.getStatType() == StatType.GROUP_CONCAT) {
            String separator = StringUtils.defaultIfBlank(item.getSeparator(), DEFAULT_SEPARATOR);
            Zssert.check(separator.indexOf('\'') < 0 && separator.indexOf('\\') < 0, ResultCode.INVALID_PARAMS,
                    "分隔符{}不合法", separator);
            return String.format("group_concat(%s%s separator '%s')", distinct ? DISTINCT : StringUtils.EMPTY, target, separator);
        }

        return String.format("%s(%s%s)", item.getStatType().name().toLowerCase(Locale.ROOT),
                distinct ? DISTINCT : StringUtils.EMPTY, target);
    }

    /**
     * 套用自定义函数：
     * <ol>
     *     <li>function 为空：原样返回列名；</li>
     *     <li>function 为函数名（如 date）：返回 {@code date(`column`)}；</li>
     *     <li>function 含 %s 占位符（如 date_format(%s,'%Y-%m')）：占位符替换成列名后返回。</li>
     * </ol>
     */
    private static String applyFunction(String function, String column) {
        if (StringUtils.isBlank(function)) {
            return column;
        }
        String trimmed = function.trim();
        if (!trimmed.contains(COLUMN_PLACEHOLDER)) {
            Zssert.checkStringMatch(trimmed, FUNCTION_PATTERN, "自定义函数{}不合法", function);
            return String.format("%s(%s)", trimmed, column);
        }
        Zssert.check(StringUtils.countMatches(trimmed, COLUMN_PLACEHOLDER) == 1, ResultCode.INVALID_PARAMS,
                "自定义函数{}只能包含一个占位符", function);
        Zssert.checkStringMatch(trimmed, FUNCTION_TEMPLATE_PATTERN, "自定义函数{}不合法", function);
        return trimmed.replace(COLUMN_PLACEHOLDER, column);
    }

    private static String toColumn(String field, Map<String, String> fieldColumnMap) {
        Zssert.check(StringUtils.isNotBlank(field), ResultCode.INVALID_PARAMS, "统计字段不能为空");
        Zssert.checkStringMatch(field, FIELD_PATTERN, "统计字段{}不合法", field);
        String column = fieldColumnMap.get(field);
        if (StringUtils.isBlank(column)) {
            // 已经是列名则直接使用，否则按驼峰转下划线处理
            column = fieldColumnMap.containsValue(field) ? field
                    : com.baomidou.mybatisplus.core.toolkit.StringUtils.camelToUnderline(field);
        }
        return "`" + column + "`";
    }

    /**
     * 分组字段的返回key：显式 alias &gt; 默认别名
     */
    private static String groupAlias(GroupField groupField, List<String> usedAliases) {
        if (StringUtils.isNotBlank(groupField.getAlias())) {
            Zssert.checkStringMatch(groupField.getAlias(), ALIAS_PATTERN, "分组别名{}不合法", groupField.getAlias());
            Zssert.check(!usedAliases.contains(groupField.getAlias()), ResultCode.INVALID_PARAMS,
                    "分组别名{}重复", groupField.getAlias());
            return groupField.getAlias();
        }
        return autoAlias(defaultGroupAlias(groupField), usedAliases);
    }

    /**
     * 分组字段默认别名：无函数用字段名，函数名合法用 函数_字段，否则退化成字段名
     */
    private static String defaultGroupAlias(GroupField groupField) {
        return functionAlias(groupField.getFunction(), groupField.getField());
    }

    private static String alias(StatReqItem item, List<String> usedAliases) {
        if (StringUtils.isNotBlank(item.getAlias())) {
            Zssert.checkStringMatch(item.getAlias(), ALIAS_PATTERN, "统计别名{}不合法", item.getAlias());
            Zssert.check(!usedAliases.contains(item.getAlias()), ResultCode.INVALID_PARAMS, "统计别名{}重复", item.getAlias());
            return item.getAlias();
        }
        return autoAlias(defaultAlias(item), usedAliases);
    }

    private static String defaultAlias(StatReqItem item) {
        // ADHOC 没有统计方式名，用函数名代替，如 date_createTime
        if (item.getStatType() == StatType.ADHOC) {
            return functionAlias(item.getFunction(), statField(item));
        }
        String name = item.getStatType().name().toLowerCase(Locale.ROOT);
        String field = statField(item);
        return StringUtils.isBlank(field) ? name : name + "_" + field;
    }

    private static String statField(StatReqItem item) {
        return StringUtils.isBlank(item.getField()) || ALL_FIELD.equals(item.getField())
                ? StringUtils.EMPTY : item.getField();
    }

    /**
     * 带自定义函数时的默认别名：函数名为合法标识符用 函数_字段，否则退化成字段名
     */
    private static String functionAlias(String function, String field) {
        if (StringUtils.isBlank(function)) {
            return StringUtils.isBlank(field) ? ALIAS_FALLBACK : field;
        }
        String trimmed = function.trim();
        boolean named = FUNCTION_PATTERN.matcher(trimmed).matches();
        if (!named || StringUtils.isBlank(field)) {
            return StringUtils.isBlank(field) ? ALIAS_FALLBACK : field;
        }
        return trimmed + "_" + field;
    }

    /**
     * 自动别名，重复时追加序号，如 count_id、count_id_2
     */
    private static String autoAlias(String alias, List<String> usedAliases) {
        Zssert.checkStringMatch(alias, ALIAS_PATTERN, "统计别名{}不合法", alias);
        String result = alias;
        int index = 1;
        while (usedAliases.contains(result)) {
            result = alias + "_" + (++index);
        }
        return result;
    }

    /**
     * 按别名顺序重排结果行，兼容数据库返回key大小写差异
     */
    private static Map<String, Object> normalize(Map<String, Object> row, List<String> aliases) {
        Map<String, Object> result = new LinkedHashMap<>();
        aliases.forEach(alias -> result.put(alias, value(row, alias)));
        return result;
    }

    private static Object value(Map<String, Object> row, String key) {
        if (CollectionUtils.isEmpty(row)) {
            return null;
        }
        if (row.containsKey(key)) {
            return row.get(key);
        }
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (key.equalsIgnoreCase(String.valueOf(entry.getKey()))) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static Map<String, String> fieldColumnMap(Class<?> entityClass) {
        if (entityClass == null || TableInfoHelper.getTableInfo(entityClass) == null) {
            return Collections.emptyMap();
        }
        return MybatisPlusConverterUtils.getFieldMapping(entityClass);
    }

    @SuppressWarnings("unchecked")
    private static <T> Class<T> resolveEntityClass(Class<T> entityClass, BaseMapper<T> mapper, QueryWrapper<T> wrapper) {
        if (entityClass != null) {
            return entityClass;
        }
        if (wrapper.getEntityClass() != null) {
            return wrapper.getEntityClass();
        }
        // mybatis mapper 是jdk动态代理，从泛型接口上推断实体类型
        Class<?> resolved = ResolvableType.forClass(mapper.getClass()).as(BaseMapper.class).getGeneric(0).resolve();
        return resolved == null ? null : (Class<T>) resolved;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StatReq {
        List<StatReqItem> items;
        List<GroupField> groupByFields;
        /**
         * 分组统计返回的最大行数，默认1000；不传时取默认值，小于等于0表示不限制
         */
        Integer limit;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StatReqItem {
        StatType statType;
        /**
         * 自定义函数，三种玩法：
         * <ol>
         *     <li>statType = ADHOC：直接作为统计表达式，如 {@code date} → {@code date(`create_time`)}；</li>
         *     <li>配合其它 statType：套在字段上再做聚合，如 SUM + {@code ifnull(%s,0)} → {@code sum(ifnull(`amount`,0))}；</li>
         *     <li>占位符 {@code %s} 代表列名，如 {@code date_format(%s,'%Y-%m')}；不占位则当作函数名。</li>
         * </ol>
         */
        String function;
        Boolean distinct;
        //字段驼峰 需要转成 数据库字段
        String field;
        /**
         * 返回值的key，默认为 统计方式_字段，如 count_id；ADHOC 默认为 函数_字段
         */
        String alias;
        /**
         * 仅 GROUP_CONCAT 生效，默认 ,
         */
        String separator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GroupField {
        /**
         * 分组字段，驼峰属性或数据库列名
         */
        String field;
        /**
         * 自定义分组函数，如 {@code date} → {@code GROUP BY date(`create_time`)}；
         * 需要多参数时用 {@code %s} 占位列名，如 {@code date_format(%s,'%Y-%m')}
         */
        String function;
        /**
         * 返回值的key，默认字段名（带函数时默认 函数_字段）
         */
        String alias;

        public static GroupField of(String field) {
            return of(field, null);
        }

        public static GroupField of(String field, String function) {
            GroupField groupField = new GroupField();
            groupField.setField(field);
            groupField.setFunction(function);
            return groupField;
        }

        /**
         * 兼容 {@code "groupByFields": ["status"]} 这种纯字符串写法
         */
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        public static GroupField ofField(String field) {
            return of(field);
        }
    }

    public enum StatType {
        COUNT,
        SUM,
        MAX,
        MIN,
        AVG,
        GROUP_CONCAT,
        /**自定义如 date(loginTime)*/
        ADHOC;
    }
}
