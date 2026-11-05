package io.zz.ecs.pay.entity.config;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 现金支付渠道参数（CASH）：线下门店收银台现结，不经任何渠道接口，也没有密钥 / 证书。
 * <p>
 * 无必填项，{@link #check()} 不做校验：现金渠道的可配置项（收银终端、优先级、状态）都在
 * {@code pay_channel} 主表，参数列只需留空 JSON。
 */
@Data
@NoArgsConstructor
public class CashChannelConfig implements IPayChannelConfig {

    /** 收款备注（选填，作为支付单备注，便于对账时区分找零 / 备用金等场景） */
    private String remark;

    /**
     * 现金渠道无需外部参数，不做校验。
     */
    @Override
    public void check() {
        // 现金无渠道密钥 / 证书，参数合法性与金额校验由支付中心与订单侧负责
    }
}
