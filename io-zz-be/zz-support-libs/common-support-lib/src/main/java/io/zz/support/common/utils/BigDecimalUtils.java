package io.zz.support.common.utils;

import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * BigDecimal 计算与比较工具。
 * <p>
 * 约定：
 * <ul>
 *     <li>比较一律使用 {@code compareTo}，避免 {@code 0.0} 与 {@code 0.00} 因 scale 不同被判为不等；</li>
 *     <li>{@code xxxIfNullToZero} 系列把 {@code null} 当作 0 处理，{@code xxxIfNullToZero} 不等于「空安全」之外的任何语义；</li>
 *     <li>需要「空值原样返回」的场景用 {@link #multiply} / {@link #divide} / {@link #format}。</li>
 * </ul>
 */
public final class BigDecimalUtils {

    /** 乘除默认精度 */
    public static final int DEFAULT_SCALE = 4;

    /** 分摊 / 均分默认精度 */
    public static final int ALLOCATE_SCALE = 2;

    /** 默认舍入模式 */
    public static final RoundingMode DEFAULT_ROUNDING_MODE = RoundingMode.HALF_UP;

    private BigDecimalUtils() {
    }

    // ===== 比较 =====

    /** 数值相等（{@code null} 与非 {@code null} 视为不相等；两者都为 {@code null} 视为相等） */
    public static boolean same(BigDecimal one, BigDecimal two) {
        if (one == null || two == null) {
            return one == null && two == null;
        }
        return one.compareTo(two) == 0;
    }

    /** 任意一方为 {@code null} 即返回 {@code false}，需要空安全请用 {@code xxxIfNullToZero} 系列 */
    public static boolean gt(BigDecimal first, BigDecimal second) {
        checkNotNull(first, second);
        return first.compareTo(second) > 0;
    }

    public static boolean ge(BigDecimal first, BigDecimal second) {
        checkNotNull(first, second);
        return first.compareTo(second) >= 0;
    }

    public static boolean lt(BigDecimal first, BigDecimal second) {
        checkNotNull(first, second);
        return first.compareTo(second) < 0;
    }

    public static boolean le(BigDecimal first, BigDecimal second) {
        checkNotNull(first, second);
        return first.compareTo(second) <= 0;
    }

    /** 大于 0 */
    public static boolean gt0(BigDecimal value) {
        checkNotNull(value);
        return value.compareTo(BigDecimal.ZERO) > 0;
    }

    /** 大于 0，{@code null} 视为 0 */
    public static boolean gt0IfNullToZero(BigDecimal value) {
        return ifNullToZero(value).compareTo(BigDecimal.ZERO) > 0;
    }

    /** 大于等于 0 */
    public static boolean ge0(BigDecimal value) {
        checkNotNull(value);
        return value.compareTo(BigDecimal.ZERO) >= 0;
    }

    /** 大于等于 0，{@code null} 视为 0（因此 {@code null} 返回 {@code true}） */
    public static boolean ge0IfNullToZero(BigDecimal value) {
        return ifNullToZero(value).compareTo(BigDecimal.ZERO) >= 0;
    }

    /** 等于 0 */
    public static boolean eq0(BigDecimal value) {
        checkNotNull(value);
        return value.compareTo(BigDecimal.ZERO) == 0;
    }

    /** 等于 0，{@code null} 视为 0 */
    public static boolean eq0IfNullToZero(BigDecimal value) {
        return ifNullToZero(value).compareTo(BigDecimal.ZERO) == 0;
    }

    /** 小于 0 */
    public static boolean lt0(BigDecimal value) {
        checkNotNull(value);
        return value.compareTo(BigDecimal.ZERO) < 0;
    }

    /** 小于 0，{@code null} 视为 0 */
    public static boolean lt0IfNullToZero(BigDecimal value) {
        return ifNullToZero(value).compareTo(BigDecimal.ZERO) < 0;
    }

    /** 小于等于 0 */
    public static boolean le0(BigDecimal value) {
        checkNotNull(value);
        return value.compareTo(BigDecimal.ZERO) <= 0;
    }

    /** 小于等于 0，{@code null} 视为 0 */
    public static boolean le0IfNullToZero(BigDecimal value) {
        return ifNullToZero(value).compareTo(BigDecimal.ZERO) <= 0;
    }

    /** {@code null} 转 0 */
    public static BigDecimal ifNullToZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    // ===== 计算 =====

    /** 相乘，任一方为 {@code null} 返回 0 */
    public static BigDecimal multiply(BigDecimal first, BigDecimal second) {
        if (first == null || second == null) {
            return BigDecimal.ZERO;
        }
        return first.multiply(second).setScale(DEFAULT_SCALE, DEFAULT_ROUNDING_MODE);
    }

    /** 相除，任一方为 {@code null} 返回 {@code null}；除数为 0 抛 {@link IllegalArgumentException} */
    public static BigDecimal divide(BigDecimal first, BigDecimal second) {
        if (first == null || second == null) {
            return null;
        }
        if (eq0(second)) {
            throw new IllegalArgumentException("除数不能为 0");
        }
        return first.divide(second, DEFAULT_SCALE, DEFAULT_ROUNDING_MODE);
    }

    /** 求和，{@code null} 元素按 0 处理 */
    public static BigDecimal sumIfNullToZero(BigDecimal... values) {
        if (values == null) {
            return BigDecimal.ZERO;
        }
        return Arrays.stream(values).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** 按映射函数求和，集合空 / {@code null}、元素 {@code null} 都按 0 处理 */
    public static <T> BigDecimal sum(Collection<T> list, Function<T, BigDecimal> function) {
        if (list == null || list.isEmpty()) {
            return BigDecimal.ZERO;
        }
        return list.stream().filter(Objects::nonNull)
                .map(function).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** 求和，结果为 0 时返回 {@code null}（用于「0 视为未设置」的字段） */
    public static <T> BigDecimal sumIfZeroToNull(Collection<T> list, Function<T, BigDecimal> function) {
        BigDecimal result = sum(list, function);
        return eq0(result) ? null : result;
    }

    /** 最大值，忽略 {@code null}；全为 {@code null} 或空数组返回 {@code null} */
    public static BigDecimal max(BigDecimal... values) {
        return Arrays.stream(Optional.ofNullable(values).orElseGet(() -> new BigDecimal[0]))
                .filter(Objects::nonNull).max(BigDecimal::compareTo).orElse(null);
    }

    /** 最小值，忽略 {@code null}；全为 {@code null} 或空数组返回 {@code null} */
    public static BigDecimal min(BigDecimal... values) {
        return Arrays.stream(Optional.ofNullable(values).orElseGet(() -> new BigDecimal[0]))
                .filter(Objects::nonNull).min(BigDecimal::compareTo).orElse(null);
    }

    /** 设置精度（HALF_UP），{@code null} 原样返回 */
    public static BigDecimal scale(BigDecimal value, int scale) {
        return value == null ? null : value.setScale(scale, DEFAULT_ROUNDING_MODE);
    }

    /** 格式化为普通字符串（非科学计数法），{@code null} 返回空串 */
    public static String format(BigDecimal value, int scale) {
        return Optional.ofNullable(value)
                .map(e -> e.setScale(scale, DEFAULT_ROUNDING_MODE).toPlainString())
                .orElse(StringUtils.EMPTY);
    }

    // ===== 分摊 / 均分 =====

    /**
     * 将 {@code total} 按 {@code rates} 比例分摊，最后一份用减法兜底保证合计等于 {@code total}。
     * <p>例：{@code allocate(100, [0.3333, 0.3333, 0.3334])} → {@code [33.33, 33.33, 33.34]}
     */
    public static List<BigDecimal> allocate(BigDecimal total, List<BigDecimal> rates) {
        return allocate(total, rates, ALLOCATE_SCALE, DEFAULT_ROUNDING_MODE);
    }

    public static List<BigDecimal> allocate(BigDecimal total, List<BigDecimal> rates,
                                            int scale, RoundingMode roundingMode) {
        checkNotNull(total);
        if (rates == null || rates.isEmpty()) {
            throw new IllegalArgumentException("分摊比例不能为空");
        }
        if (rates.size() == 1) {
            return new ArrayList<>(List.of(total));
        }
        List<BigDecimal> result = new ArrayList<>(rates.size());
        BigDecimal allocated = BigDecimal.ZERO;
        for (int i = 0; i < rates.size() - 1; i++) {
            BigDecimal part = total.multiply(ifNullToZero(rates.get(i))).setScale(scale, roundingMode);
            result.add(part);
            allocated = allocated.add(part);
        }
        result.add(total.subtract(allocated));
        return result;
    }

    /**
     * 按权重分摊，权重全为 0 时全部返回 0。
     * <p>例：{@code allocateByWeight(100, [1, 1, 2])} → {@code [25.00, 25.00, 50.00]}
     */
    public static List<BigDecimal> allocateByWeight(BigDecimal total, List<BigDecimal> weights) {
        return allocateByWeight(total, weights, ALLOCATE_SCALE, DEFAULT_ROUNDING_MODE);
    }

    public static List<BigDecimal> allocateByWeight(BigDecimal total, List<BigDecimal> weights,
                                                    int scale, RoundingMode roundingMode) {
        checkNotNull(total);
        if (weights == null || weights.isEmpty()) {
            throw new IllegalArgumentException("分摊权重不能为空");
        }
        BigDecimal weightSum = sum(weights, Function.identity());
        if (eq0(weightSum)) {
            return weights.stream().map(w -> BigDecimal.ZERO.setScale(scale, roundingMode))
                    .collect(Collectors.toList());
        }
        List<BigDecimal> rates = weights.stream()
                .map(w -> ifNullToZero(w).divide(weightSum, DEFAULT_SCALE + 4, roundingMode))
                .collect(Collectors.toList());
        return allocate(total, rates, scale, roundingMode);
    }

    /** 均分为 {@code count} 份（默认 2 位小数），最后一份用减法兜底 */
    public static List<BigDecimal> equalDivide(BigDecimal value, int count) {
        return equalDivide(value, count, ALLOCATE_SCALE, DEFAULT_ROUNDING_MODE);
    }

    /** 均分为 {@code count} 份，最后一份用减法兜底保证合计等于 {@code value} */
    public static List<BigDecimal> equalDivide(BigDecimal value, int count, int scale, RoundingMode roundingMode) {
        checkNotNull(value);
        if (count <= 0) {
            throw new IllegalArgumentException("均分份数必须大于 0");
        }
        if (count == 1) {
            return new ArrayList<>(List.of(value));
        }
        BigDecimal single = value.divide(BigDecimal.valueOf(count), scale, roundingMode);
        List<BigDecimal> result = new ArrayList<>(count);
        for (int i = 0; i < count - 1; i++) {
            result.add(single);
        }
        result.add(value.subtract(single.multiply(BigDecimal.valueOf(count - 1))));
        return result;
    }

    private static void checkNotNull(BigDecimal... values) {
        for (BigDecimal value : values) {
            Objects.requireNonNull(value, "BigDecimal 不能为 null");
        }
    }
}
