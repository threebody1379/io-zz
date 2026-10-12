package io.zz.support.common.utils;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;

import java.math.BigDecimal;

/**
 * GeoHash 编码工具（标准 geohash，base32 字符表去掉 a/i/l/o）。
 * <p>
 * 编码思路：经度 [-180,180] 与纬度 [-90,90] 交替二分区间，按「经度位、纬度位」交错输出比特流，
 * 每 5 个比特映射为 1 个 base32 字符（字符首位落在经度上）。字符越长精度越高：
 * <pre>
 * 4 位 ≈ 39.1km × 19.5km；6 位 ≈ 1.2km × 0.6km；7 位 ≈ 152.9m × 152.9m
 * </pre>
 */
public final class GeoHashUtils {

    private static final char[] BASE32 = "0123456789bcdefghjkmnpqrstuvwxyz".toCharArray();

    private static final double MIN_LNG = -180.0D;
    private static final double MAX_LNG = 180.0D;
    private static final double MIN_LAT = -90.0D;
    private static final double MAX_LAT = 90.0D;

    private GeoHashUtils() {
    }

    /**
     * 根据经纬度计算 geohash。
     *
     * @param lng    经度，范围 [-180, 180]
     * @param lat    纬度，范围 [-90, 90]
     * @param length geohash 长度，1-12 之间，通常取 6
     * @return geohash 字符串
     */
    public static String encode(BigDecimal lng, BigDecimal lat, int length) {
        Zssert.checkNonNull(lng, "经度不能为空");
        Zssert.checkNonNull(lat, "纬度不能为空");
        return encode(lng.doubleValue(), lat.doubleValue(), length);
    }

    /**
     * 根据经纬度计算 geohash。
     *
     * @param lng    经度，范围 [-180, 180]
     * @param lat    纬度，范围 [-90, 90]
     * @param length geohash 长度，1-12 之间，通常取 6
     * @return geohash 字符串
     */
    public static String encode(double lng, double lat, int length) {
        Zssert.isTrue(length > 0 && length <= 12, ResultCode.INVALID_PARAMS, "geohash 长度必须在 1-12 之间");
        Zssert.isTrue(lng >= MIN_LNG && lng <= MAX_LNG, ResultCode.INVALID_PARAMS, "经度超出合法范围 [-180, 180]");
        Zssert.isTrue(lat >= MIN_LAT && lat <= MAX_LAT, ResultCode.INVALID_PARAMS, "纬度超出合法范围 [-90, 90]");

        StringBuilder geohash = new StringBuilder(length);
        double lngMin = MIN_LNG, lngMax = MAX_LNG;
        double latMin = MIN_LAT, latMax = MAX_LAT;
        boolean isLng = true;
        int bits = 0;
        int currentChar = 0;
        while (geohash.length() < length) {
            if (isLng) {
                double mid = (lngMin + lngMax) / 2;
                if (lng >= mid) {
                    currentChar = (currentChar << 1) | 1;
                    lngMin = mid;
                } else {
                    currentChar <<= 1;
                    lngMax = mid;
                }
            } else {
                double mid = (latMin + latMax) / 2;
                if (lat >= mid) {
                    currentChar = (currentChar << 1) | 1;
                    latMin = mid;
                } else {
                    currentChar <<= 1;
                    latMax = mid;
                }
            }
            isLng = !isLng;
            if (++bits == 5) {
                geohash.append(BASE32[currentChar]);
                bits = 0;
                currentChar = 0;
            }
        }
        return geohash.toString();
    }
}
