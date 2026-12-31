package io.zz.mdm.store.domain.config;

/**
 * 虚拟店铺参数（VIRTUAL）：当前无类型专属字段，config 可为空。
 */
public class VirtualStoreConfig implements IStoreConfig {

    @Override
    public void check() {
        // 虚拟店铺暂无专属参数
    }
}
