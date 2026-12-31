package io.zz.ecs.pay.entity.config;

import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 模拟支付渠道参数（MOCK）：仅用于本地联调与自动化测试，不产生真实资金流转。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MockChannelConfig implements IPayChannelConfig {

    /** 下单是否直接返回成功（true-模拟支付成功 / false-保持待支付，由 /callback 驱动） */
    private Boolean autoSuccess;

    /**
     * 模拟异步通知签名密钥：回调按「请求头 Mock-Signature 与本值一致」验签。
     * <b>必填</b>：为空时回调一律拒绝，避免任何人伪造通知把订单置为已支付 / 已退款。
     */
    private String signKey;

    /**
     * 校验模拟渠道参数：签名密钥必填且长度不得过短。
     */
    @Override
    public void check() {
        Zssert.checkStringNotEmpty(signKey, "模拟渠道签名密钥不能为空");
        Zssert.isTrue(signKey.length() >= 8, "模拟渠道签名密钥长度不能小于8");
    }
}
