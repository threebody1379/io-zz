package io.zz.support.dao.mybatisplus.plugins.encrypt;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AESEncryptorTest {

    /**
     * AES-256 密钥（Base64，32 字节），仅测试使用
     */
    private static final String AES_256_KEY = "DaSBN/1xWrso06cI0mJcL8YnjbDFK1IvxwKF1UCk+no=";

    private final IEncryptor encryptor = new AESEncryptor(AES_256_KEY);

    @Test
    void shouldRoundTrip() {
        String plain = "zhangsan@gmail.com";

        String cipherText = encryptor.encrypt(plain);

        assertNotEquals(plain, cipherText, "明文不应原样落库");
        assertEquals(plain, encryptor.decrypt(cipherText));
    }

    @Test
    void shouldSupportChineseAndLongText() {
        String plain = "上海市浦东新区张江镇科苑路88号A座1101室";

        assertEquals(plain, encryptor.decrypt(encryptor.encrypt(plain)));
    }

    @Test
    void shouldBeDeterministic_forEqualQuery() {
        String plain = "13800138000";

        assertEquals(encryptor.encrypt(plain), encryptor.encrypt(plain), "相同明文必须得到相同密文, 否则无法等值检索");
        assertNotEquals(encryptor.encrypt(plain), encryptor.encrypt("13800138001"));
    }

    @Test
    void shouldNotBeDecryptedByOtherKey() {
        String cipherText = encryptor.encrypt("zhangsan@gmail.com");

        assertThrows(RuntimeException.class, () -> new AESEncryptor(base64Key(32)).decrypt(cipherText));
    }

    @Test
    void shouldKeepNullAndEmpty() {
        assertNull(encryptor.encrypt(null));
        assertEquals("", encryptor.encrypt(""));
        assertNull(encryptor.decrypt(null));
        assertEquals("", encryptor.decrypt(""));
    }

    @Test
    void shouldRejectIllegalKey() {
        assertThrows(RuntimeException.class, () -> new AESEncryptor(""));
        assertThrows(RuntimeException.class, () -> new AESEncryptor("not-base64-key"));
        assertThrows(RuntimeException.class, () -> new AESEncryptor(base64Key(15)), "密钥长度必须是 16/24/32 字节");
    }

    @Test
    void shouldAcceptAes128AndAes192Key() {
        assertEquals("a@b.com", new AESEncryptor(base64Key(16)).decrypt(new AESEncryptor(base64Key(16)).encrypt("a@b.com")));
        assertEquals("a@b.com", new AESEncryptor(base64Key(24)).decrypt(new AESEncryptor(base64Key(24)).encrypt("a@b.com")));
    }

    private static String base64Key(int length) {
        byte[] key = new byte[length];
        for (int i = 0; i < length; i++) {
            key[i] = (byte) (i + 1);
        }
        return Base64.getEncoder().encodeToString(key);
    }
}
