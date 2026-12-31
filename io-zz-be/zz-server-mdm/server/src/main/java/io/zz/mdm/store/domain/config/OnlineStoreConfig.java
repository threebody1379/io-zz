package io.zz.mdm.store.domain.config;

import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 线上店铺参数（ONLINE）：线上平台类型。
 * 平台类型枚举经 web-options 的 fields[].values 下发，前端按枚举值渲染下拉。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OnlineStoreConfig implements IStoreConfig {

    /** 线上平台类型（必填） */
    private OnlinePlatformType platformType;

    @Override
    public void check() {
        Zssert.checkNonNull(platformType, "线上平台类型不能为空");
    }

    /** 线上平台类型：由 web-options 下发，前端只做展示映射。 */
    public enum OnlinePlatformType {
        TAOBAO("淘宝"),
        JD("京东"),
        DOUYIN("抖音"),
        PDD("拼多多"),
        OTHER("其他"),
        ;

        private final String desc;

        OnlinePlatformType(String desc) {
            this.desc = desc;
        }

        public String getDesc() {
            return desc;
        }
    }
}
