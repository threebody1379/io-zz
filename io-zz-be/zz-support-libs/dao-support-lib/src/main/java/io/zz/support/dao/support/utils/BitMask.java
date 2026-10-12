package io.zz.support.dao.support.utils;

import com.google.common.collect.ImmutableList;
import io.zz.support.common.enums.AppEnvEnum;
import lombok.NonNull;
import org.apache.commons.lang3.tuple.Pair;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 提供通用的 bit 位操作的接口。需要支持 bit 位的枚举实现该接口。参考如下：
 * <pre>
 *     @Getter
 *     @AllArgsConstructor
 *     enum  TestMask implements BitMask {
 *         TEST1(1<<0),
 *         TEST2(1<<1)
 *         ;
 *
 *         long mask;
 *         @Override
 *         public long getMask() {
 *             return mask;
 *         }
 *     }
 *     // feature 是存在 DB 中的值
 *     long l = TestMask.TEST1.enableBit(feature);
 *
 *     Set<BitMask> bitMasks = BitMask.enabledBitMasks(TestMask.values(), feature);
 * </pre>
 */
public interface BitMask {
    long getMask();

    String name();

    default long enableBit(Long value) {
        if (value == null) {
            return getMask();
        }
        return value | getMask();
    }

    static long enableBits(Long value, BitMask... masks) {
        for (final BitMask mask : masks) {
            value = mask.enableBit(value);
        }
        return value;
    }

    static long enableBits(Long value, @NonNull Collection<? extends BitMask> masks) {
        return enableBits(value, masks.toArray(new BitMask[0]));
    }

    default long disableBit(Long value) {
        if (value == null) {
            return 0;
        }
        return value & ~getMask();
    }

    static long disableBits(Long value, BitMask... masks) {
        for (final BitMask mask : masks) {
            value = mask.disableBit(value);
        }
        return value;
    }

    static long disableBits(Long value, @NonNull Collection<? extends BitMask> masks) {
        return disableBits(value, masks.toArray(new BitMask[0]));
    }

    default long toggleBit(Long value, boolean enabled) {
        if (enabled) {
            return enableBit(value);
        } else {
            return disableBit(value);
        }
    }

    static long toggle(Long value, BitMask k1, Boolean v1) {
        return toggle(value, ImmutableList.of(Pair.of(k1, v1)));
    }

    static long toggle(Long value, BitMask k1, Boolean v1, BitMask k2, Boolean v2) {
        return toggle(value, ImmutableList.of(Pair.of(k1, v1), Pair.of(k2, v2)));
    }

    static long toggle(Long value, BitMask k1, Boolean v1, BitMask k2, Boolean v2, BitMask k3, Boolean v3) {
        return toggle(value, ImmutableList.of(Pair.of(k1, v1), Pair.of(k2, v2), Pair.of(k3, v3)));
    }

    static long toggle(Long value, BitMask k1, Boolean v1, BitMask k2, Boolean v2, BitMask k3, Boolean v3, BitMask k4, Boolean v4) {
        return toggle(value, ImmutableList.of(Pair.of(k1, v1), Pair.of(k2, v2), Pair.of(k3, v3), Pair.of(k4, v4)));
    }

    /**
     * 根据初始值以及 kv来返回最终的bitMask. usage : toggle(0L, Enum1, false, Enum2, true, Enum3, true)
     *
     * @return
     */
    static long toggle(Long value, BitMask k1, Boolean v1, BitMask k2, Boolean v2, BitMask k3, Boolean v3, BitMask k4, Boolean v4, BitMask k5, Boolean v5) {
        return toggle(value, ImmutableList.of(Pair.of(k1, v1), Pair.of(k2, v2), Pair.of(k3, v3), Pair.of(k4, v4), Pair.of(k5, v5)));
    }

    static long toggle(Long value, List<Pair<BitMask, Boolean>> entries) {
        List<Pair<BitMask, Boolean>> entryList = entries.stream()
                .filter(p -> p.getKey() != null && p.getValue() != null)
                .collect(Collectors.toList());

        long result = Optional.ofNullable(value).orElse(0L);
        for (Pair<BitMask, Boolean> entry : entryList) {
            result = entry.getValue() ? enableBits(result, entry.getKey()) : disableBits(result, entry.getKey());
        }
        return result;
    }

    default boolean isEnabled(Long value) {
        if (value == null) {
            return false;
        }
        return (value & getMask()) > 0;
    }

    default boolean isDisabled(Long value) {
        if (value == null) {
            return false;
        }
        return (value & getMask()) == 0;
    }


    default String buildSql(AppEnvEnum env, String columnName, boolean enabled) {
        return buildSql(env, columnName, enabled, this);
    }

    default String buildConditionSql(AppEnvEnum env, String columnName, boolean enabled) {
        return buildConditionSql(env, columnName, enabled, this);
    }

    static String buildSql(AppEnvEnum env, String columnName, boolean enabled, BitMask... masks) {
        if (env == AppEnvEnum.unittest) {
            long mask = Arrays.stream(masks).map(BitMask::getMask).reduce((x, y) -> x | y).orElse(0L);
            if (enabled) {
                return String.format("%s = bitor(%s, %s)", columnName, columnName, mask);
            } else {
                return String.format("%s = bitand(%s, bitnot(%s))", columnName, columnName, mask);
            }
        } else {
            long mask = Arrays.stream(masks).map(BitMask::getMask).reduce((x, y) -> x | y).orElse(0L);
            if (enabled) {
                return String.format("%s = (%s | %s)", columnName, columnName, mask);
            } else {
                return String.format("%s = (%s & ~%s)", columnName, columnName, mask);
            }
        }
    }

    static String buildConditionSql(AppEnvEnum env, String columnName, boolean enabled, BitMask... masks) {
        if (env == AppEnvEnum.unittest) {
            long mask = Arrays.stream(masks).map(BitMask::getMask).reduce((x, y) -> x | y).orElse(0L);
            if (enabled) {
                return String.format("(bitand(%s, %s) > 0)", columnName, mask);
            } else {
                return String.format("(bitand(%s, %s) = 0)", columnName, mask);
            }
        } else {
            long mask = Arrays.stream(masks).map(BitMask::getMask).reduce((x, y) -> x | y).orElse(0L);
            if (enabled) {
                return String.format("((%s & %s) > 0)", columnName, mask);
            } else {
                return String.format("((%s & %s) = 0)", columnName, mask);
            }
        }
    }

    static String buildConditionSqlAllMatch(AppEnvEnum env, String columnName, boolean enabled, BitMask... masks) {
        long mask = Arrays.stream(masks).map(BitMask::getMask).reduce((x, y) -> x | y).orElse(0L);
        if (env != AppEnvEnum.unittest) {
            if (enabled) {
                return String.format("((%s & %s) = %s)", columnName, mask, mask);
            } else {
                return String.format("((%s & %s) = 0)", columnName, mask);
            }
        } else {
            if (enabled) {
                return String.format("(bitand(%s, %s) = %s)", columnName, mask, mask);
            } else {
                return String.format("(bitand(%s, %s) = 0)", columnName, mask);
            }
        }
    }

    static <T extends BitMask> Set<T> getEnabledBitMasks(T[] masks, Long value) {
        if (value == null || value == 0) {
            return Collections.emptySet();
        }
        return Arrays.stream(masks).filter(e -> e.isEnabled(value)).collect(Collectors.toSet());
    }
}
