package io.zz.ecs.pay.entity.config;

import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 银联渠道参数（UNIONPAY）。
 * <p>
 * 注意：{@code certPassword} 属于渠道密钥，当前随渠道配置以 JSON 明文保存，
 * 仅对管理端可见；后续接入 KMS 时应改为密文存储 + 运行时解密。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UnionPayChannelConfig implements IPayChannelConfig {

    /** 银联商户号 */
    private String merchantId;

    /** 签名证书路径（或证书内容） */
    private String certPath;

    /** 签名证书密码 */
    private String certPassword;

    /** 异步通知地址 */
    private String callbackUrl;

    /**
     * 校验银联渠道参数：必填项校验。
     */
    @Override
    public void check() {
        Zssert.checkStringNotEmpty(merchantId, "银联商户号不能为空");
        Zssert.checkStringNotEmpty(certPath, "银联签名证书不能为空");
    }
}
