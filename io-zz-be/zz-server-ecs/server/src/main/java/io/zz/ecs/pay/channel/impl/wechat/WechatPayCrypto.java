package io.zz.ecs.pay.channel.impl.wechat;

import io.zz.ecs.pay.entity.config.WechatChannelConfig;
import io.zz.ecs.pay.channel.PayRsa;
import io.zz.support.common.exception.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 微信支付专属的签名与报文加解密（APIv3）。
 * <p>
 * 与支付宝的差异集中在这里，因此放在渠道包内而不是公共 support：
 * <ul>
 *     <li>请求签名串为 {@code 方法\nURL\n时间戳\n随机串\n报文\n}，并需要拼 {@code WECHATPAY2-SHA256-RSA2048} 授权头；</li>
 *     <li>回调验签基于 {@code Wechatpay-Signature/Timestamp/Nonce/Serial} 四个头 + 平台公钥；</li>
 *     <li>回调 resource 用 APIv3 密钥做 AES-256-GCM 解密；</li>
 *     <li>JSAPI / APP 唤起参数各自有固定的签名串结构。</li>
 * </ul>
 */
@Slf4j
final class WechatPayCrypto {

    private static final String AUTH_SCHEMA = "WECHATPAY2-SHA256-RSA2048";
    /** 回调时间戳允许的偏移（秒），防重放 */
    private static final long CALLBACK_TIME_TOLERANCE = 300L;

    private WechatPayCrypto() {
    }

    /**
     * 构造带签名的请求头。
     *
     * @param urlPath 参与签名的路径，必须与实际请求的 path + query 完全一致
     */
    static Map<String, String> authHeaders(WechatChannelConfig config, String method, String urlPath, String body) {
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String nonce = randomNonce();
        String message = method + "\n" + urlPath + "\n" + timestamp + "\n" + nonce + "\n" + body + "\n";
        String signature = PayRsa.sign(config.getPrivateKey(), message);
        String authorization = AUTH_SCHEMA + " mchid=\"" + config.getMchId()
                + "\",nonce_str=\"" + nonce
                + "\",signature=\"" + signature
                + "\",timestamp=\"" + timestamp
                + "\",serial_no=\"" + config.getSerialNo() + "\"";

        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", authorization);
        headers.put("Accept", "application/json");
        headers.put("User-Agent", "zz-ecs-pay/1.0");
        return headers;
    }

    /**
     * 回调验签：四个头齐备 + 公钥ID匹配 + 时间戳在窗口内 + RSA 验签通过。
     */
    static boolean verifyCallback(WechatChannelConfig config, Map<String, String> headers, String body) {
        String timestamp = header(headers, "Wechatpay-Timestamp");
        String nonce = header(headers, "Wechatpay-Nonce");
        String signature = header(headers, "Wechatpay-Signature");
        String serial = header(headers, "Wechatpay-Serial");
        if (!StringUtils.hasText(timestamp) || !StringUtils.hasText(nonce)
                || !StringUtils.hasText(signature) || !StringUtils.hasText(body)) {
            log.warn("微信回调缺少验签头");
            return false;
        }
        // 公钥模式下 Wechatpay-Serial 为公钥ID，与配置不一致说明不是发给本商户的报文。
        // fail-closed：未配置公钥ID一律拒绝。原来的写法是「配置为空就跳过」，
        // 一旦有人漏配 platformSerialNo，任何序列号都能通过，这道校验形同虚设
        if (!StringUtils.hasText(config.getPlatformSerialNo())) {
            log.warn("微信渠道未配置支付公钥ID，拒绝回调: mchId={}", config.getMchId());
            return false;
        }
        if (!config.getPlatformSerialNo().equals(serial)) {
            log.warn("微信回调公钥ID不匹配: expect={}, actual={}", config.getPlatformSerialNo(), serial);
            return false;
        }
        try {
            long skew = Math.abs(Instant.now().getEpochSecond() - Long.parseLong(timestamp));
            if (skew > CALLBACK_TIME_TOLERANCE) {
                log.warn("微信回调时间戳超出窗口: skew={}s", skew);
                return false;
            }
        } catch (NumberFormatException e) {
            return false;
        }
        String message = timestamp + "\n" + nonce + "\n" + body + "\n";
        return PayRsa.verify(config.getPlatformPublicKey(), message, signature);
    }

    /**
     * 解密回调 resource（AEAD_AES_256_GCM）。
     */
    static String decryptResource(WechatChannelConfig config, String ciphertext,
                                  String associatedData, String nonce) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            SecretKeySpec keySpec = new SecretKeySpec(
                    config.getApiV3Key().getBytes(StandardCharsets.UTF_8), "AES");
            GCMParameterSpec spec = new GCMParameterSpec(128, nonce.getBytes(StandardCharsets.UTF_8));
            cipher.init(Cipher.DECRYPT_MODE, keySpec, spec);
            if (StringUtils.hasText(associatedData)) {
                cipher.updateAAD(associatedData.getBytes(StandardCharsets.UTF_8));
            }
            byte[] plain = cipher.doFinal(Base64.getDecoder().decode(ciphertext));
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("微信回调报文解密失败: %s", e.getMessage());
        }
    }

    /**
     * JSAPI / 小程序唤起参数：签名串为 appId\ntimeStamp\nnonceStr\npackage\n。
     */
    static Map<String, Object> jsapiPayParams(WechatChannelConfig config, String prepayId) {
        String timeStamp = String.valueOf(Instant.now().getEpochSecond());
        String nonceStr = randomNonce();
        String packageValue = "prepay_id=" + prepayId;
        String message = config.getAppId() + "\n" + timeStamp + "\n" + nonceStr + "\n" + packageValue + "\n";

        Map<String, Object> payParams = new LinkedHashMap<>();
        payParams.put("appId", config.getAppId());
        payParams.put("timeStamp", timeStamp);
        payParams.put("nonceStr", nonceStr);
        payParams.put("package", packageValue);
        payParams.put("signType", "RSA");
        payParams.put("paySign", PayRsa.sign(config.getPrivateKey(), message));
        return payParams;
    }

    /**
     * APP 唤起参数：字段名与微信开放平台 SDK 一致，签名串为 appId\ntimestamp\nnoncestr\nprepayId\n。
     */
    static Map<String, Object> appPayParams(WechatChannelConfig config, String prepayId) {
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String nonceStr = randomNonce();
        String message = config.getAppId() + "\n" + timestamp + "\n" + nonceStr + "\n" + prepayId + "\n";

        Map<String, Object> payParams = new LinkedHashMap<>();
        payParams.put("appid", config.getAppId());
        payParams.put("partnerid", config.getMchId());
        payParams.put("prepayid", prepayId);
        payParams.put("package", "Sign=WXPay");
        payParams.put("noncestr", nonceStr);
        payParams.put("timestamp", timestamp);
        payParams.put("sign", PayRsa.sign(config.getPrivateKey(), message));
        return payParams;
    }

    private static String randomNonce() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 请求头大小写不敏感取值（微信发送的是 Wechatpay-* 形式）。
     */
    private static String header(Map<String, String> headers, String name) {
        if (headers == null) {
            return null;
        }
        return headers.entrySet().stream()
                .filter(e -> e.getKey().equalsIgnoreCase(name))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }

}
