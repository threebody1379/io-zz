package io.zz.sns.external.adapter;

import io.zz.sns.external.entity.Account;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 按平台大类路由适配器；新平台只需新增 {@link PlatformAdapter} 实现并注册为 Spring Bean。
 */
@Component
public class PlatformAdapterRegistry {

    private final Map<Account.Platform, PlatformAdapter> adapters;

    public PlatformAdapterRegistry(List<PlatformAdapter> adapters) {
        this.adapters = adapters.stream().collect(Collectors.toMap(
                PlatformAdapter::platform, Function.identity(), (a, b) -> a, LinkedHashMap::new));
    }

    public PlatformAdapter getAdapter(Account.Platform platform) {
        Zssert.checkNonNull(platform, ResultCode.INVALID_PARAMS, "平台不能为空");
        PlatformAdapter adapter = adapters.get(platform);
        Zssert.checkNonNull(adapter, ResultCode.INVALID_PARAMS, "平台[" + platform + "]暂未接入");
        return adapter;
    }

    /** 平台是否具备可用适配器；未接入的平台定时任务直接跳过 */
    public boolean isSupported(Account.Platform platform) {
        PlatformAdapter adapter = platform == null ? null : adapters.get(platform);
        return adapter != null && adapter.supported();
    }
}
