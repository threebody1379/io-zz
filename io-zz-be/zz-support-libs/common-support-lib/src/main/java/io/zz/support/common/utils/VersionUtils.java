package io.zz.support.common.utils;

/**
 * 语义化版本比较工具（按 "." 分段，逐段数值比较，缺段视为 0）
 */
public final class VersionUtils {

    private VersionUtils() {
    }

    /**
     * 比较语义化版本号
     *
     * @return 负数表示 {@code v1 < v2}，0 表示相等，正数表示 {@code v1 > v2}；
     * 任一为 {@code null}/空白时，{@code null} 视为更小
     */
    public static int compareVersion(String v1, String v2) {
        if (isBlank(v1) && isBlank(v2)) {
            return 0;
        }
        if (isBlank(v1)) {
            return -1;
        }
        if (isBlank(v2)) {
            return 1;
        }
        String[] a = v1.split("\\.");
        String[] b = v2.split("\\.");
        int len = Math.max(a.length, b.length);
        for (int i = 0; i < len; i++) {
            int x = i < a.length ? parse(a[i]) : 0;
            int y = i < b.length ? parse(b[i]) : 0;
            if (x != y) {
                return Integer.compare(x, y);
            }
        }
        return 0;
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
