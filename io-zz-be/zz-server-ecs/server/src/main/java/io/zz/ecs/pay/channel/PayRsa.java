package io.zz.ecs.pay.channel;

import io.zz.support.common.exception.ResultCode;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * RSA2（SHA256withRSA）签名原语，渠道无关。
 * <p>
 * 只负责「给定待签名串 → 产出签名 / 校验签名」，待签名串的拼装规则各渠道不同，
 * 由各渠道包内的签名类负责（微信 {@code WechatPayCrypto}、支付宝 {@code AlipaySigner}）。
 */
public final class PayRsa {

    private static final String SIGN_ALGORITHM = "SHA256withRSA";

    private PayRsa() {
    }

    /**
     * RSA2 签名，返回 Base64。
     */
    public static String sign(String privateKey, String message) {
        try {
            Signature signature = Signature.getInstance(SIGN_ALGORITHM);
            signature.initSign(parsePrivateKey(privateKey));
            signature.update(message.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature.sign());
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("渠道私钥签名失败: %s", e.getMessage());
        }
    }

    /**
     * RSA2 验签。
     */
    public static boolean verify(String publicKey, String message, String base64Sign) {
        if (publicKey == null || base64Sign == null || message == null) {
            return false;
        }
        try {
            Signature signature = Signature.getInstance(SIGN_ALGORITHM);
            signature.initVerify(parsePublicKey(publicKey));
            signature.update(message.getBytes(StandardCharsets.UTF_8));
            return signature.verify(Base64.getDecoder().decode(base64Sign));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 解析私钥：兼容 PKCS#8 PEM 与纯 Base64。
     */
    public static PrivateKey parsePrivateKey(String privateKey) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(stripPem(privateKey));
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(keyBytes));
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("渠道私钥格式错误: %s", e.getMessage());
        }
    }

    /**
     * 解析公钥：兼容 X.509 PEM 与纯 Base64。
     */
    public static PublicKey parsePublicKey(String publicKey) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(stripPem(publicKey));
            return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(keyBytes));
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("渠道公钥格式错误: %s", e.getMessage());
        }
    }

    /**
     * 去掉 PEM 头尾与空白字符。
     */
    private static String stripPem(String key) {
        return key.replaceAll("-----[A-Z ]+-----", "")
                .replaceAll("\\s", "");
    }
}
