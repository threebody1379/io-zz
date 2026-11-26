package io.zz.mdm.store.domain.config;

import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 线下门店参数（OFFLINE）：收银终端号 + 省市区。
 * 省市区名称与编码一起保存，编码对应 md_region.code，便于展示与检索；不参与租户隔离。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OfflineStoreConfig implements IStoreConfig {

    /** 收银终端号（必填，线下支付渠道使用该终端号） */
    private String terminalNo;

    /** 省名称 */
    private String province;

    /** 省编码（region.code，必填） */
    private String provinceCode;

    /** 市名称 */
    private String city;

    /** 市编码（region.code，必填） */
    private String cityCode;

    /** 区/县名称 */
    private String district;

    /** 区/县编码（region.code，必填） */
    private String districtCode;

    @Override
    public void check() {
        Zssert.checkStringNotEmpty(terminalNo, "收银终端号不能为空");
        Zssert.checkStringNotEmpty(provinceCode, "省份不能为空");
        Zssert.checkStringNotEmpty(cityCode, "城市不能为空");
        Zssert.checkStringNotEmpty(districtCode, "区/县不能为空");
    }
}
