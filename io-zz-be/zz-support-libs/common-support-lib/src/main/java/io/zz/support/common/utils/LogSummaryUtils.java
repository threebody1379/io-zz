package io.zz.support.common.utils;

import com.google.common.collect.MapDifference;
import com.google.common.collect.Maps;
import com.google.common.collect.Sets;
import io.zz.support.common.json.JsonUtil;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import org.apache.commons.lang3.StringUtils;

import java.util.AbstractMap;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * 变更日志摘要工具：把「旧值 / 新值」做 JSON 字段级 diff，再按声明式 {@link Maker} 生成人类可读的摘要行。
 * <p>
 * 典型用法（事件 handler 内）：
 * <pre>{@code
 * MapDifference<String, Object> diff = LogSummaryUtils.diff(payload.getOldValue(), payload.getNewValue());
 * if (diff.areEqual()) return;
 * List<String> summaries = LogSummaryUtils.make(diff, payload.getOldValue(), payload.getNewValue(), makers);
 * }</pre>
 * <p>
 * 实现基于 Jackson 3（{@link JsonUtil}）+ Guava，不依赖 fastjson / spring-core，
 * 便于放在 common-support-lib 给各服务共用；{@code Map<String, Object>} 替代参考实现中的
 * {@code JSONObject} 作为元素/嵌套对象的载体。
 */
public class LogSummaryUtils {

    /** 基类字段：由框架维护，不参与业务变更 diff */
    public static final Set<String> DEFAULT_IGNORE_FIELD_SET =
            Set.of("creatorId", "creator", "createTime", "modifierId", "modifier", "modifyTime");

    private LogSummaryUtils() {
    }

    // ===== diff =====

    public static MapDifference<String, Object> diff(Object oldValue, Object newValue) {
        return diff(oldValue, newValue, DEFAULT_IGNORE_FIELD_SET, Set.of());
    }

    public static MapDifference<String, Object> diff(Object oldValue, Object newValue, Set<String> ignoreKeys) {
        return diff(oldValue, newValue, ignoreKeys, Set.of());
    }

    /**
     * 对比两个对象的 JSON 表示，返回 Guava {@link MapDifference}。
     * <p>
     * 嵌套 Map / List 会先扁平化（{@code a.b} / {@code a[0].b}），因此 ignoreKeys 与
     * ignoreKeyPatterns 对嵌套字段同样生效；oldValue 为 null 时所有字段落入
     * {@code entriesOnlyOnRight()}（新增场景），newValue 为 null 时落入
     * {@code entriesOnlyOnLeft()}（删除场景）。
     */
    public static MapDifference<String, Object> diff(Object oldValue, Object newValue,
                                                     Set<String> ignoreKeys, Set<String> ignoreKeyPatterns) {
        Map<String, Object> left = flatten(toMap(oldValue));
        Map<String, Object> right = flatten(toMap(newValue));

        Set<String> ignores = Optional.ofNullable(ignoreKeys).orElse(Set.of());
        Set<String> patterns = Optional.ofNullable(ignoreKeyPatterns).orElse(Set.of());
        if (!ignores.isEmpty()) {
            left = Maps.filterKeys(left, key -> !ignores.contains(key));
            right = Maps.filterKeys(right, key -> !ignores.contains(key));
        }
        if (!patterns.isEmpty()) {
            left = Maps.filterKeys(left, key -> patterns.stream().noneMatch(p -> simpleMatch(p, key)));
            right = Maps.filterKeys(right, key -> patterns.stream().noneMatch(p -> simpleMatch(p, key)));
        }
        return Maps.difference(left, right);
    }

    /**
     * 简单通配匹配，替代 spring-core 的 PatternMatchUtils#simpleMatch（common-support-lib 不依赖 spring）。
     * 仅支持 {@code *} 匹配任意字符，其余部分按字面量处理。
     */
    public static boolean simpleMatch(String pattern, String key) {
        if (StringUtils.isBlank(pattern) || key == null) {
            return false;
        }
        String regex = Arrays.stream(pattern.split("\\*", -1))
                .map(Pattern::quote)
                .collect(Collectors.joining(".*"));
        return Pattern.matches(regex, key);
    }

    private static Map<String, Object> toMap(Object value) {
        if (value == null) {
            return Map.of();
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((k, v) -> result.put(String.valueOf(k), v));
            return result;
        }
        return JsonUtil.toMap(JsonUtil.toJsonString(value));
    }

    private static Map<String, Object> flatten(Map<String, Object> map) {
        return map.entrySet().stream()
                .flatMap(LogSummaryUtils::flatten)
                .collect(LinkedHashMap::new,
                        (m, e) -> m.put(e.getKey(), e.getValue()), LinkedHashMap::putAll);
    }

    private static Stream<Map.Entry<String, Object>> flatten(Map.Entry<String, Object> entry) {
        if (entry == null) {
            return Stream.empty();
        }
        if (entry.getValue() instanceof Map<?, ?> nested) {
            return nested.entrySet().stream()
                    .flatMap(e -> flatten(new AbstractMap.SimpleEntry<String, Object>(
                            entry.getKey() + "." + e.getKey(), e.getValue())));
        }
        if (entry.getValue() instanceof List<?> list) {
            List<?> sorted = list.stream()
                    .sorted(Comparator.comparing(String::valueOf))
                    .toList();
            return IntStream.range(0, sorted.size())
                    .mapToObj(i -> new AbstractMap.SimpleEntry<String, Object>(
                            entry.getKey() + "[" + i + "]", sorted.get(i)))
                    .flatMap(LogSummaryUtils::flatten);
        }
        return Stream.of(entry);
    }

    /**
     * 按指定字段把列表转成 key → 元素 的 Map，用于列表级 diff。
     * left 传新值列表、right 传旧值列表（与 {@link #listDiffSummary} 的「新增 / 删除」判定一致）。
     */
    private static MapDifference<String, Object> diffList(List<?> newValues, List<?> oldValues, String keyField) {
        return Maps.difference(keyedBy(newValues, keyField), keyedBy(oldValues, keyField));
    }

    private static Map<String, Object> keyedBy(List<?> values, String keyField) {
        if (values == null) {
            return Map.of();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        values.forEach(e -> {
            Map<String, Object> item = toMap(e);
            result.putIfAbsent(String.valueOf(item.get(keyField)), item);
        });
        return result;
    }

    /**
     * 对比两个列表并按「新增 / 删除 / 修改」生成摘要。
     *
     * @param newValues         变更后的列表
     * @param oldValues         变更前的列表
     * @param diffKey           元素的主键字段名（如 id / code）
     * @param ignoreKeys        元素内部不参与 diff 的字段
     * @param ignoreKeyPatterns 元素内部不参与 diff 的通配字段
     * @param displayFunc       元素摘要渲染
     */
    public static String listDiffSummary(List<?> newValues, List<?> oldValues,
                                         String diffKey, Set<String> ignoreKeys, Set<String> ignoreKeyPatterns,
                                         Function<Map<String, Object>, String> displayFunc) {
        if ((newValues == null || newValues.isEmpty()) && (oldValues == null || oldValues.isEmpty())) {
            return StringUtils.EMPTY;
        }
        MapDifference<String, Object> difference = diffList(newValues, oldValues, diffKey);
        List<String> summaries = new java.util.ArrayList<>();

        if (!difference.entriesOnlyOnLeft().isEmpty()) {
            summaries.add("新增: " + difference.entriesOnlyOnLeft().values().stream()
                    .map(e -> display(asMap(e), displayFunc))
                    .collect(Collectors.joining(". ")));
        }
        if (!difference.entriesOnlyOnRight().isEmpty()) {
            summaries.add("删除: " + difference.entriesOnlyOnRight().values().stream()
                    .map(e -> display(asMap(e), displayFunc))
                    .collect(Collectors.joining(". ")));
        }
        if (!difference.entriesDiffering().isEmpty()) {
            String updates = difference.entriesDiffering().values().stream()
                    .map(e -> {
                        Map<String, Object> newItem = asMap(e.leftValue());
                        Map<String, Object> oldItem = asMap(e.rightValue());
                        if (diff(newItem, oldItem, ignoreKeys, ignoreKeyPatterns).areEqual()) {
                            return null;
                        }
                        return "修改: " + display(oldItem, displayFunc) + " 修改为 " + display(newItem, displayFunc);
                    })
                    .filter(Objects::nonNull)
                    .collect(Collectors.joining(". "));
            if (StringUtils.isNotBlank(updates)) {
                summaries.add(updates);
            }
        }
        return String.join("\n", summaries);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> ? (Map<String, Object>) value : toMap(value);
    }

    private static String display(Map<String, Object> item, Function<Map<String, Object>, String> displayFunc) {
        return displayFunc.apply(item);
    }

    // ===== 摘要生成 =====

    public static <T> List<String> make(MapDifference<String, Object> difference, T oldValue, T newValue,
                                        List<Maker<T>> makers) {
        return makers.stream()
                .filter(p -> p.getMatcher().test(difference))
                .map(e -> e.getReader().apply(oldValue, newValue))
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toList());
    }

    public interface Maker<T> {
        /** 值变动匹配 */
        Predicate<MapDifference<String, Object>> getMatcher();

        /** summary 输出 */
        BiFunction<T, T, String> getReader();
    }

    @NoArgsConstructor
    @AllArgsConstructor
    @Data
    @Builder
    public static class AdhocMaker<T> implements Maker<T> {
        @NonNull
        Predicate<MapDifference<String, Object>> matcher;
        @NonNull
        BiFunction<T, T, String> reader;
    }

    @Builder
    @Getter
    public static class InsertMaker<T> implements Maker<T> {
        String key;
        @NonNull
        String name;
        @NonNull
        Function<T, String> reader;

        public String getKey() {
            return Objects.requireNonNullElse(key, "id");
        }

        @Override
        public Predicate<MapDifference<String, Object>> getMatcher() {
            return e -> e.entriesOnlyOnRight().containsKey(getKey());
        }

        @Override
        public BiFunction<T, T, String> getReader() {
            return (oldValue, newValue) -> String.format("【新增%s】: %s", name, reader.apply(newValue));
        }
    }

    @Builder
    @Getter
    public static class CompoundMaker<T> implements Maker<T> {
        @NonNull
        Set<String> keys;
        @NonNull
        String name;
        @NonNull
        Function<T, String> reader;

        @Override
        public Predicate<MapDifference<String, Object>> getMatcher() {
            return e -> !Sets.intersection(keys, e.entriesDiffering().keySet()).isEmpty();
        }

        @Override
        public BiFunction<T, T, String> getReader() {
            return (oldValue, newValue) -> String.format("【%s】: %s -> %s", name,
                    oldValueSummary(oldValue, reader), reader.apply(newValue));
        }
    }

    @Builder
    @Getter
    public static class SimpleMaker<T> implements Maker<T> {
        @NonNull
        String key;
        @NonNull
        String name;
        @NonNull
        Function<T, String> reader;

        @Override
        public Predicate<MapDifference<String, Object>> getMatcher() {
            return e -> e.entriesDiffering().containsKey(getKey());
        }

        @Override
        public BiFunction<T, T, String> getReader() {
            return (oldValue, newValue) -> String.format("【%s】: %s -> %s", getName(),
                    oldValueSummary(oldValue, reader), reader.apply(newValue));
        }
    }

    @Builder
    @Getter
    public static class KeyPatternMaker<T> implements Maker<T> {
        @NonNull
        String keyPattern;
        @NonNull
        String name;
        @NonNull
        Function<T, String> reader;

        @Override
        public Predicate<MapDifference<String, Object>> getMatcher() {
            return e -> Sets.union(e.entriesOnlyOnLeft().keySet(),
                            Sets.union(e.entriesOnlyOnRight().keySet(), e.entriesDiffering().keySet())).stream()
                    .anyMatch(key -> simpleMatch(keyPattern, key));
        }

        @Override
        public BiFunction<T, T, String> getReader() {
            return (oldValue, newValue) -> String.format("【%s】: %s -> %s", getName(),
                    oldValueSummary(oldValue, reader), reader.apply(newValue));
        }
    }

    @Builder
    @Getter
    public static class InlineListMaker<T> implements Maker<T> {
        @NonNull
        String elementKey;
        @NonNull
        String name;
        @NonNull
        Function<T, List<?>> reader;
        @NonNull
        Function<Map<String, Object>, String> elementReader;
        Set<String> ignoreFields;
        Set<String> ignoreKeyPatterns;

        public Set<String> getIgnoreFields() {
            return Objects.requireNonNullElse(ignoreFields, DEFAULT_IGNORE_FIELD_SET);
        }

        /** 注意：参考实现此处误返回 ignoreFields，本实现修正为 ignoreKeyPatterns */
        public Set<String> getIgnoreKeyPatterns() {
            return Objects.requireNonNullElse(ignoreKeyPatterns, Set.of());
        }

        @Override
        public Predicate<MapDifference<String, Object>> getMatcher() {
            return e -> !e.entriesDiffering().isEmpty();
        }

        @Override
        public BiFunction<T, T, String> getReader() {
            return (oldValue, newValue) -> {
                List<?> oldList = Optional.ofNullable(oldValue).map(reader::apply).orElse(List.of());
                String summary = listDiffSummary(reader.apply(newValue), oldList, elementKey,
                        getIgnoreFields(), getIgnoreKeyPatterns(), elementReader);
                return Optional.ofNullable(StringUtils.defaultIfBlank(summary, null))
                        .map(e -> String.format("【%s】: %s", name, e))
                        .orElse(null);
            };
        }
    }

    private static <T> String oldValueSummary(T oldValue, Function<T, String> reader) {
        return Optional.ofNullable(oldValue).map(reader).orElse(StringUtils.EMPTY);
    }
}
