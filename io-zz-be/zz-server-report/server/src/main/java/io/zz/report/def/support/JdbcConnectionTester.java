package io.zz.report.def.support;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * 独立的 JDBC 连接测试器：不依赖 Spring 数据源，也不会把连接放进业务连接池。
 */
@Slf4j
@Component
public class JdbcConnectionTester {

    private static final int LOGIN_TIMEOUT_SECONDS = 5;

    public DataSourceTestResult test(String driverClass, String jdbcUrl, String username, String password,
                                     String testQuery) {
        long start = System.currentTimeMillis();
        String safeUrl = sanitizeUrl(jdbcUrl);
        if (StringUtils.isBlank(driverClass)) {
            return fail("JDBC 驱动类不能为空", start, safeUrl, driverClass);
        }
        if (StringUtils.isBlank(jdbcUrl)) {
            return fail("JDBC URL 不能为空", start, safeUrl, driverClass);
        }

        int previousTimeout = DriverManager.getLoginTimeout();
        try {
            Class.forName(driverClass);
            DriverManager.setLoginTimeout(LOGIN_TIMEOUT_SECONDS);
            try (Connection connection = DriverManager.getConnection(
                    jdbcUrl, StringUtils.trimToNull(username), password)) {
                if (!connection.isValid(LOGIN_TIMEOUT_SECONDS)) {
                    return fail("连接无效", start, safeUrl, driverClass);
                }
                DatabaseMetaData metaData = connection.getMetaData();
                String productName = metaData.getDatabaseProductName();
                String productVersion = metaData.getDatabaseProductVersion();
                executeTestQuery(connection, testQuery);

                return DataSourceTestResult.builder()
                        .success(true)
                        .message("连接成功")
                        .elapsedMillis(System.currentTimeMillis() - start)
                        .productName(productName)
                        .productVersion(productVersion)
                        .jdbcUrl(safeUrl)
                        .driverClass(driverClass)
                        .build();
            }
        } catch (ClassNotFoundException e) {
            log.warn("数据源驱动未引入: {}", driverClass);
            return fail("JDBC 驱动未引入: " + driverClass, start, safeUrl, driverClass);
        } catch (SQLException e) {
            log.warn("数据源连接失败, url={}, driver={}", safeUrl, driverClass, e);
            return fail("连接失败: " + e.getMessage(), start, safeUrl, driverClass);
        } finally {
            DriverManager.setLoginTimeout(previousTimeout);
        }
    }

    private void executeTestQuery(Connection connection, String testQuery) throws SQLException {
        String sql = StringUtils.isBlank(testQuery) ? "select 1" : testQuery;
        try (Statement statement = connection.createStatement();
             ResultSet ignored = statement.executeQuery(sql)) {
            ignored.next();
        }
    }

    private DataSourceTestResult fail(String message, long start, String jdbcUrl, String driverClass) {
        return DataSourceTestResult.builder()
                .success(false)
                .message(message)
                .elapsedMillis(System.currentTimeMillis() - start)
                .jdbcUrl(jdbcUrl)
                .driverClass(driverClass)
                .build();
    }

    /**
     * 有些驱动把口令写在 URL 参数里，返回给前端前统一打码。
     */
    private String sanitizeUrl(String jdbcUrl) {
        if (jdbcUrl == null) {
            return null;
        }
        return jdbcUrl.replaceAll("(?i)(password=)[^&;]*", "$1***");
    }
}
