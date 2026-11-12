package io.zz.infra.seqno.codec;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;

import java.math.BigInteger;

/**
 * 模板参数解析的小工具，供解析器与各段策略共用。
 */
public final class CodeArgs {

    /** ${seq} 未显式指定位数时的默认位数 */
    public static final int DEFAULT_SEQ_LENGTH = 5;

    private CodeArgs() {
    }

    /**
     * 按 ':' 拆分，保留空位（如 seq:6:36:U）。日期格式里的 ':' 由 date 段自行整体使用，不走这里。
     */
    public static String[] split(String arg) {
        return arg == null || arg.isEmpty() ? new String[0] : arg.split(":", -1);
    }

    public static int intArg(String[] a, int idx, int def) {
        if (a.length <= idx || a[idx] == null || a[idx].isBlank()) {
            return def;
        }
        try {
            return Integer.parseInt(a[idx].trim());
        } catch (NumberFormatException e) {
            Zssert.check(false, ResultCode.INVALID_PARAMS, "模板参数不是数字: {0}", a[idx]);
            return def;
        }
    }

    /**
     * 指定进制与位数下流水号的上界（不含），溢出时钳到 Long.MAX_VALUE。
     */
    public static long capacity(int radix, int length) {
        BigInteger cap = BigInteger.valueOf(radix).pow(Math.max(1, length));
        BigInteger max = BigInteger.valueOf(Long.MAX_VALUE);
        return cap.compareTo(max) > 0 ? Long.MAX_VALUE : cap.longValue();
    }
}
