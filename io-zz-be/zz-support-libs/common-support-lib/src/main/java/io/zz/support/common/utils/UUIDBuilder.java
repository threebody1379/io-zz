package io.zz.support.common.utils;

import java.util.Random;
import java.util.UUID;

public class UUIDBuilder {

    private static final String SPLITOR = "-";
    private static final String BLANK = "";

    public static String BASE_STRING = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

    public static String[] BASE_CHARS = new String[] {"a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k", "l", "m",
            "n", "o", "p", "q", "r", "s", "t", "u", "v", "w", "x", "y", "z", "0", "1", "2", "3", "4", "5", "6", "7",
            "8", "9", "A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M", "N", "O", "P", "Q", "R", "S",
            "T", "U", "V", "W", "X", "Y", "Z"};

    /**
     * 去除人眼容易混淆的字符，如 o，l
     */
    private static final String BASE32_ALPHA_BET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    // UUID 32位
    public static String generateLongUuid() {
        return generateLongUuid(true);
    }

    // UUID 32位
    public static String generateLongUuid(boolean isUpperCase) {
        String uuid = UUID.randomUUID().toString().replace(SPLITOR, BLANK);
        if (isUpperCase) {
            return uuid.toUpperCase();
        }
        return uuid.toLowerCase();
    }

    // UUID转为8位
    public static String generateShortUuid() {
        StringBuilder shortBuffer = new StringBuilder(8);
        String uuid = UUID.randomUUID().toString().replace(SPLITOR, BLANK);
        for (int i = 0; i < 8; i++) {
            String str = uuid.substring(i * 4, i * 4 + 4);
            int x = Integer.parseInt(str, 16);
            shortBuffer.append(BASE_CHARS[x % 0x3E]);
        }
        return shortBuffer.toString();
    }

    /**
     *  产生指定长度的随机字符串，每个字符串用 ABCDEFGHJKLMNPQRSTUVWXYZ23456789 标示, 并统一使用大写
     * @param length 随机字符串长度
     * @return 随机字符串。
     */
    public static String generateCode(int length) {
        Random random = new Random();
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            int number = random.nextInt(BASE32_ALPHA_BET.length());
            sb.append(BASE32_ALPHA_BET.charAt(number));
        }
        return sb.toString();
    }

    // length表示生成字符串的长度
    public static String getRandomString(int length) {
        Random random = new Random();
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            int number = random.nextInt(BASE_STRING.length());
            sb.append(BASE_STRING.charAt(number));
        }
        return sb.toString();
    }
}
