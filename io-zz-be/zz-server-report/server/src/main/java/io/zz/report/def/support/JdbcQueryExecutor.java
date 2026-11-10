package io.zz.report.def.support;

import io.zz.report.def.entity.ReportDataSource;
import io.zz.report.engine.ResultSetConverter;
import io.zz.report.engine.SplResult;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * 设计器预览：用数据源 JDBC 直连执行翻译好的只读 SQL。
 * <p>
 * 不走润乾 SPL 引擎，避免预览依赖 SPL 数据源配置刷新；行数与超时均做限制，
 * SQL 由 {@code ReportDslTranslator} 生成（标识符白名单 + 值转义），不接受原始 SQL。
 */
@Slf4j
@Component
public class JdbcQueryExecutor {

    private static final int LOGIN_TIMEOUT_SECONDS = 5;

    private static final int QUERY_TIMEOUT_SECONDS = 15;

    public SplResult execute(ReportDataSource dataSource, String sql, int maxRows) {
        Zssert.checkStringNotEmpty(dataSource.getDriverClass(), "数据源未配置 JDBC 驱动");
        Zssert.checkStringNotEmpty(dataSource.getJdbcUrl(), "数据源未配置 JDBC URL");
        Zssert.checkStringNotEmpty(sql, "预览 SQL 不能为空");
        Zssert.check(maxRows > 0, ResultCode.INVALID_PARAMS, "预览行数必须大于 0");

        long start = System.currentTimeMillis();
        int previousTimeout = DriverManager.getLoginTimeout();
        try {
            Class.forName(dataSource.getDriverClass());
            DriverManager.setLoginTimeout(LOGIN_TIMEOUT_SECONDS);
            try (Connection connection = DriverManager.getConnection(
                    dataSource.getJdbcUrl(),
                    StringUtils.trimToNull(dataSource.getUsername()),
                    dataSource.getPassword());
                 Statement statement = connection.createStatement()) {
                statement.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
                statement.setMaxRows(maxRows);
                try (ResultSet rs = statement.executeQuery(sql)) {
                    SplResult result = ResultSetConverter.read(rs, maxRows);
                    result.setElapsedMillis(System.currentTimeMillis() - start);
                    return result;
                }
            }
        } catch (ClassNotFoundException e) {
            throw ResultCode.RUNTIME_EXCEPTION.toException(
                    "JDBC 驱动未引入: " + dataSource.getDriverClass(), e);
        } catch (SQLException e) {
            log.warn("设计器预览执行失败, dataSource={}, sql={}", dataSource.getCode(), sql, e);
            throw ResultCode.RUNTIME_EXCEPTION.toException("预览数据失败: " + e.getMessage(), e);
        } finally {
            DriverManager.setLoginTimeout(previousTimeout);
        }
    }
}
