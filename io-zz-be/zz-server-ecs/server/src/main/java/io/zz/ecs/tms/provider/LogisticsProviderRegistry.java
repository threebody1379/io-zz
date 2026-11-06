package io.zz.ecs.tms.provider;

import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 承运商适配器路由：按 {@link LogisticsSupplier.Type#getProviderClass()} 从 Spring 容器取 Bean，
 * 不再要求适配器实现 {@code supportType()}，也不需要在启动时维护 Map。
 * <p>
 * 新增适配器只需补枚举项的 providerClass；类未装配 / 装配多个时统一转成业务异常。
 */
@Component
@RequiredArgsConstructor
public class LogisticsProviderRegistry {

    private final ApplicationContext applicationContext;

    public LogisticsProvider get(LogisticsSupplier.Type type) {
        Zssert.checkNonNull(type, "物流供应商类型不能为空");
        try {
            return applicationContext.getBean(type.getProviderClass());
        } catch (NoSuchBeanDefinitionException e) {
            throw ResultCode.INVALID_PARAMS.toException("物流供应商类型[{}]暂未接入适配器", type);
        }
    }

    /**
     * 已装配适配器的类型，供前端下拉选项区分「可对接 / 未接入」。
     */
    public Set<LogisticsSupplier.Type> supportedTypes() {
        return Arrays.stream(LogisticsSupplier.Type.values())
                .filter(e -> applicationContext.getBeanNamesForType(e.getProviderClass()).length > 0)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
