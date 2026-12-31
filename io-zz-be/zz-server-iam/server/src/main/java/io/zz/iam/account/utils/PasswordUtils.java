package io.zz.iam.account.utils;

import io.zz.support.common.exception.Zssert;
import io.zz.iam.IamResultCode;
import lombok.experimental.UtilityClass;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.security.SecureRandom;

@UtilityClass
public class PasswordUtils {
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String PASSWORD_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!@#$%^&*";
    private static final int RANDOM_PASSWORD_LENGTH = 16;

   public String encode(String rawPassword) {
        return passwordEncoder.encode(rawPassword);
    }

    /**
     * 生成一个随机明文密码（仅用于未提供密码时的兜底，调用方需自行 encode 后落库）
     */
    public String generateRandomPassword() {
        StringBuilder sb = new StringBuilder(RANDOM_PASSWORD_LENGTH);
        for (int i = 0; i < RANDOM_PASSWORD_LENGTH; i++) {
            sb.append(PASSWORD_CHARS.charAt(RANDOM.nextInt(PASSWORD_CHARS.length())));
        }
        return sb.toString();
    }

    public void ensureMatch(String rawPassword, String encodedPassword) {
        Zssert.check(passwordEncoder.matches(rawPassword, encodedPassword),
                IamResultCode.PASSWORD_ERROR);
    }

    public boolean isMatch(String rawPassword, String encodedPassword) {
        return passwordEncoder.matches(rawPassword, encodedPassword);
    }

}
