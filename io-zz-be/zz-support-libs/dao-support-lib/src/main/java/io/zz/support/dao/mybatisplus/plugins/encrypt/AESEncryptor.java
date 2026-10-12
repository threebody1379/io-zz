package io.zz.support.dao.mybatisplus.plugins.encrypt;

import io.zz.support.common.exception.Zssert;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;

/**
 * AES 加密器：{@code AES/GCM/NoPadding}，密钥为 Base64 编码的 16/24/32 字节（AES-128/192/256）。
 * <p>
 * IV 由密钥派生（固定值）而非随机生成，因此<strong>同一明文始终得到同一密文</strong>：
 * 这是加密字段能继续用 {@code =} / {@code IN} 做等值检索的前提（见 {@link EncryptInterceptor}）；
 * 代价是密文会泄露「两行数据是否相同」，属于可检索加密的固有取舍，随机 IV 更安全但字段将不可检索。
 * <p>
 * 密文格式：{@code Base64(cipherText)}（IV 不入库，解密时按密钥重新派生）。
 */
public class AESEncryptor implements IEncryptor {

    private static final String AES = "AES";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    /**
     * GCM 标签长度 128 位
     */
    private static final int TAG_LENGTH_BIT = 128;
    /**
     * IV 标准长度 12 字节
     */
    private static final int IV_LENGTH_BYTE = 12;
    private static final byte[] IV_DERIVE_SALT = "io.zz.encrypt.iv".getBytes(StandardCharsets.UTF_8);

    private final SecretKeySpec keySpec;
    private final byte[] iv;

    public AESEncryptor(String base64Key) {
        byte[] keyBytes = parseKey(base64Key);
        this.keySpec = new SecretKeySpec(keyBytes, AES);
        this.iv = deriveIv(keyBytes);
    }

    @Override
    public String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) {
            return plain;
        }
        return Base64.getEncoder().encodeToString(doFinal(Cipher.ENCRYPT_MODE, plain.getBytes(StandardCharsets.UTF_8)));
    }

    @Override
    public String decrypt(String cipherText) {
        if (cipherText == null || cipherText.isEmpty()) {
            return cipherText;
        }
        try {
            byte[] plainBytes = doFinal(Cipher.DECRYPT_MODE, Base64.getDecoder().decode(cipherText));
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("字段解密失败, 密钥不正确或数据不是有效密文", exception);
        }
    }

    private byte[] doFinal(int mode, byte[] content) {
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(mode, keySpec, new GCMParameterSpec(TAG_LENGTH_BIT, iv));
            return cipher.doFinal(content);
        } catch (Exception exception) {
            throw new IllegalStateException(Cipher.ENCRYPT_MODE == mode ? "字段加密失败" : "字段解密失败", exception);
        }
    }

    private static byte[] parseKey(String base64Key) {
        Zssert.checkStringNotEmpty(base64Key, "字段加密已开启, 必须配置 io.zz.support.dao.encrypt.key");
        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(base64Key);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("字段加密密钥必须是 Base64 字符串", exception);
        }
        Zssert.isTrue(keyBytes.length == 16 || keyBytes.length == 24 || keyBytes.length == 32,
                "字段加密密钥长度必须为 16/24/32 字节(AES-128/192/256), 当前为 " + keyBytes.length + " 字节");
        return keyBytes;
    }

    /**
     * 由密钥派生固定 IV：保证密文确定性（可等值检索），同时不把 IV 暴露在密文里
     */
    private static byte[] deriveIv(byte[] keyBytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(keyBytes);
            digest.update(IV_DERIVE_SALT);
            return Arrays.copyOf(digest.digest(), IV_LENGTH_BYTE);
        } catch (Exception exception) {
            throw new IllegalStateException("初始化字段加密器失败", exception);
        }
    }
}
