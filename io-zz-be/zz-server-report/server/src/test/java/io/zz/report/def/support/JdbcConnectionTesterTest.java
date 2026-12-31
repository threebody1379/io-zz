package io.zz.report.def.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用 H2 内存库验证连接测试的成功/失败分支，不依赖外部数据库。
 */
class JdbcConnectionTesterTest {

    private final JdbcConnectionTester tester = new JdbcConnectionTester();

    @Test
    void successWithH2() {
        DataSourceTestResult result = tester.test("org.h2.Driver", "jdbc:h2:mem:report_ok;DB_CLOSE_DELAY=-1",
                "sa", "", "select 1");

        assertTrue(result.isSuccess(), result.getMessage());
        assertTrue(result.getProductName().contains("H2"));
    }

    @Test
    void failWhenTestQueryInvalid() {
        DataSourceTestResult result = tester.test("org.h2.Driver", "jdbc:h2:mem:report_fail;DB_CLOSE_DELAY=-1",
                "sa", "", "select * from not_exists_table");

        assertFalse(result.isSuccess());
        assertTrue(result.getMessage().startsWith("连接失败"));
    }

    @Test
    void failWhenDriverMissing() {
        DataSourceTestResult result = tester.test("com.example.NotExistsDriver", "jdbc:example://127.0.0.1/db",
                "u", "p", "select 1");

        assertFalse(result.isSuccess());
        assertTrue(result.getMessage().contains("驱动未引入"));
    }
}
