package io.zz.report.engine;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 润乾引擎接入冒烟测试：不依赖业务 MySQL，直接跑一段纯 SPL 表达式。
 */
class SplEngineTest {

    @Test
    void executeSplExpression() {
        SplProperties properties = new SplProperties();
        // 单测不查 report_datasource 表，走 classpath 的 raqsoftConfig.xml
        properties.setUseDatabaseConfig(false);
        SplEngine engine = new SplEngine(properties);

        SplResult result = engine.execute("=to(1,10).new(~:id, ~*~:square)", List.of(), 5);

        assertEquals(2, result.getColumns().size());
        assertEquals(5, result.getRowCount());
        assertFalse(result.getRows().get(0).isEmpty());
    }
}
