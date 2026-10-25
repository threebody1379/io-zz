package io.zz.ecs.pay.entity.config;

import io.zz.ecs.pay.channel.PayRsa;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 支付宝渠道参数（ALIPAY）。
 * <p>
 * 注意：{@code privateKey} 属于渠道密钥，当前随渠道配置以 JSON 明文保存，
 * 仅对管理端可见；后续接入 KMS 时应改为密文存储 + 运行时解密。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AlipayChannelConfig implements IPayChannelConfig {

    /** 应用 AppID */
    private String appId;

    /** 应用私钥 */
    private String privateKey;

    /** 支付宝公钥 */
    private String alipayPublicKey;

    /** 网关地址（默认 https://openapi.alipay.com/gateway.do） */
    private String gateway;

    /** 异步通知地址 */
    private String callbackUrl;

    /**
     * 校验支付宝渠道参数：必填项 + 公私钥格式（保存即解析，格式错误立刻暴露）。
     */
    @Override
    public void check() {
        Zssert.checkStringNotEmpty(appId, "支付宝 appId 不能为空");
        Zssert.checkStringNotEmpty(privateKey, "支付宝应用私钥不能为空");
        Zssert.checkStringNotEmpty(alipayPublicKey, "支付宝公钥不能为空");
        PayRsa.parsePrivateKey(privateKey);
        PayRsa.parsePublicKey(alipayPublicKey);
    }
}
