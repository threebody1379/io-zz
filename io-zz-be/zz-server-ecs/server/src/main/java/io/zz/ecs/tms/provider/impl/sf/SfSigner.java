package io.zz.ecs.tms.provider.impl.sf;

import io.zz.ecs.tms.entity.config.SfConfig;
import io.zz.support.common.exception.ResultCode;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 顺丰丰桥 MD5 数字签名与表单编码。
 * <p>
 * 官方规则：{@code toVerifyText = msgData + timestamp + checkWord}（注意顺序），
 * 因业务报文可能含 {@code +} / 空格等特殊字符，先整体 URLEncode，再取 MD5 摘要字节做 Base64，
 * 得到报文中的 {@code msgDigest}；所有表单参数值同样需要 URL 编码。
 */
final class SfSigner {

    private SfSigner() {
    }

    static String msgDigest(String msgData, String timestamp, String checkWord) {
        String text = URLEncoder.encode(msgData + timestamp + checkWord, StandardCharsets.UTF_8);
        try {
            byte[] md5 = MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(md5);
        } catch (NoSuchAlgorithmException e) {
            throw ResultCode.RUNTIME_EXCEPTION.toException("MD5 摘要算法不可用", e);
        }
    }

    static String form(SfConfig config, String serviceCode, String timestamp, String digest, String msgData) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("partnerID", config.getPartnerId());
        params.put("requestID", UUID.randomUUID().toString());
        params.put("serviceCode", serviceCode);
        params.put("timestamp", timestamp);
        params.put("msgDigest", digest);
        params.put("msgData", msgData);
        return params.entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }
}
