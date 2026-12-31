package io.zz.infra.seqno.codec;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 编码中日期片段的精度，同时作为流水重置周期。
 * <p>
 * level 越大表示越细（SECOND 最细）。重置周期不得细于编码日期精度，否则同一段编码文本内
 * 流水被归零会产生重复编码，故 {@code effective = min(configured, template)}。
 */
@Getter
@AllArgsConstructor
public enum DateGranularity {
    NONE(0, null),
    YEAR(1, DateTimeFormatter.ofPattern("yyyy")),
    MONTH(2, DateTimeFormatter.ofPattern("yyyyMM")),
    DAY(3, DateTimeFormatter.ofPattern("yyyyMMdd")),
    HOUR(4, DateTimeFormatter.ofPattern("yyyyMMddHH")),
    MINUTE(5, DateTimeFormatter.ofPattern("yyyyMMddHHmm")),
    SECOND(6, DateTimeFormatter.ofPattern("yyyyMMddHHmmss")),
    ;

    private final int level;
    private final DateTimeFormatter formatter;

    /**
     * 当前周期键；NONE 返回 null 表示永不重置。
     */
    public String periodKey(LocalDateTime now) {
        return formatter == null ? null : now.format(formatter);
    }

    public static DateGranularity byLevel(int level) {
        for (DateGranularity g : values()) {
            if (g.level == level) {
                return g;
            }
        }
        return NONE;
    }

    /**
     * 从 DateTimeFormatter 模式推断最细粒度（忽略单引号内的字面量）。
     * 注意大小写：{@code M} 是月、{@code m} 是分钟；{@code D} 是年天、{@code d} 是月天。
     */
    public static DateGranularity ofPattern(String pattern) {
        if (pattern == null || pattern.isEmpty()) {
            return NONE;
        }
        DateGranularity finest = NONE;
        boolean quoted = false;
        for (char c : pattern.toCharArray()) {
            if (c == '\'') {
                quoted = !quoted;
                continue;
            }
            if (quoted) {
                continue;
            }
            DateGranularity cur = switch (c) {
                case 's', 'S', 'n', 'N', 'A' -> SECOND;
                case 'm' -> MINUTE;
                case 'H', 'h', 'k', 'K', 'a', 'B' -> HOUR;
                case 'd', 'D', 'F', 'E', 'e', 'c', 'w', 'W' -> DAY;
                case 'M', 'L', 'Q', 'q' -> MONTH;
                case 'y', 'Y', 'u' -> YEAR;
                default -> NONE;
            };
            if (cur.level > finest.level) {
                finest = cur;
            }
        }
        return finest;
    }
}
