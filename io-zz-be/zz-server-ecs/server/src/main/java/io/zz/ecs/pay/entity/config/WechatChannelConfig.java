package io.zz.ecs.pay.entity.config;

import io.zz.ecs.pay.channel.PayRsa;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Optional;

/**
 * 微信支付渠道参数（WECHAT，APIv3）。
 * <p>
 * 注意：{@code apiV3Key} / {@code privateKey} / {@code platformPublicKey} 属于渠道密钥，
 * 当前随渠道配置以 JSON 明文保存，仅对管理端可见；后续接入 KMS 时应改为密文存储 + 运行时解密。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WechatChannelConfig implements IPayChannelConfig {

    /** 公众号 / 小程序 / 开放平台 AppID */
    private String appId;

    /** 商户号 */
    private String mchId;

    /** APIv3 密钥（32 位，用于回调报文 AES-256-GCM 解密） */
    private String apiV3Key;

    /** 商户 API 证书序列号（请求签名头 Wechatpay-Serial） */
    private String serialNo;

    /** 商户 API 私钥（PKCS#8 文本，请求签名用） */
    private String privateKey;

    /**
     * 微信支付公钥（或平台证书公钥，PEM / 纯 Base64）：回调验签用。
     * 不配置则无法校验回调真实性，支付通知会被拒绝。
     */
    private String platformPublicKey;

    /** 微信支付公钥ID / 平台证书序列号：与回调头 Wechatpay-Serial 比对 */
    private String platformSerialNo;

    /** API 网关地址，为空时使用官方默认地址 */
    private String apiBaseUrl;

    /** 异步通知地址 */
    private String callbackUrl;

    /**
     * 校验微信渠道参数：必填项 + APIv3 密钥长度 + 公私钥格式（保存即解析，格式错误立刻暴露）。
     */
    @Override
    public void check() {
        Zssert.checkStringNotEmpty(appId, "微信 appId 不能为空");
        Zssert.checkStringNotEmpty(mchId, "微信商户号不能为空");
        Zssert.checkStringNotEmpty(apiV3Key, "微信 APIv3 密钥不能为空");
        Zssert.isTrue(Optional.ofNullable(apiV3Key).orElse("").length() == 32, "微信 APIv3 密钥必须为32位");
        Zssert.checkStringNotEmpty(serialNo, "微信商户证书序列号不能为空");
        Zssert.checkStringNotEmpty(privateKey, "微信商户私钥不能为空");
        // 回调验签依赖平台公钥，缺失等于放任伪造回调，故强制必填
        Zssert.checkStringNotEmpty(platformPublicKey, "微信支付公钥不能为空");
        Zssert.checkStringNotEmpty(platformSerialNo, "微信支付公钥ID不能为空");
        // 保存时就尝试解析密钥：格式错误立刻暴露，不必等到真实下单或回调才报错
        PayRsa.parsePrivateKey(privateKey);
        PayRsa.parsePublicKey(platformPublicKey);
    }
}
