package io.zz.support.dao.mybatisplus.plugins;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 慢查询阈值的默认值回归测试：修复前默认是 10 毫秒（{@code orElse(10L)}），会导致开启后几乎所有
 * SQL 都告警；修复后默认 10 秒，且可被配置项 {@code io.zz.support.dao.slow-query.threshold-millis} 覆盖。
 */
class SlowQueryInterceptorTest {

    @Test
    void defaultThresholdShouldBe10SecondsNot10Millis() {
        SlowQueryInterceptor interceptor = SlowQueryInterceptor.builder().build();
        assertEquals(10000L, interceptor.getThreshold());
    }

    @Test
    void thresholdFromConfigShouldBeHonored() {
        SlowQueryInterceptor interceptor = SlowQueryInterceptor.builder().threshold(500L).build();
        assertEquals(500L, interceptor.getThreshold());
    }
}
