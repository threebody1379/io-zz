package io.zz.report.def.support;

import io.zz.report.def.entity.ReportDataSource;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 读取数据源的表/字段元数据，供报表设计器做表、字段选择。
 * <p>
 * 用业务 JDBC 驱动直连（不是润乾 SPL 连接），只读取 DatabaseMetaData，不执行报表 SQL。
 */
@Slf4j
@Component
public class JdbcMetadataReader {

    private static final int LOGIN_TIMEOUT_SECONDS = 5;

    private static final int MAX_TABLES = 500;

    private static final int MAX_COLUMNS = 500;

    public List<TableMeta> listTables(ReportDataSource dataSource) {
        List<TableMeta> tables = withConnection(dataSource, (metaData, catalog, schema) -> {
            List<TableMeta> result = new ArrayList<>();
            try (ResultSet rs = metaData.getTables(catalog, schema, "%", new String[]{"TABLE", "VIEW"})) {
                while (rs.next() && result.size() < MAX_TABLES) {
                    result.add(TableMeta.builder()
                            .tableName(rs.getString("TABLE_NAME"))
                            .tableType(rs.getString("TABLE_TYPE"))
                            .tableSchema(rs.getString("TABLE_SCHEM"))
                            .remarks(rs.getString("REMARKS"))
                            .build());
                }
            }
            result.sort(Comparator.comparing(TableMeta::getTableName, String.CASE_INSENSITIVE_ORDER));
            return result;
        });
        return tables;
    }

    public List<ColumnMeta> listColumns(ReportDataSource dataSource, String table) {
        return withConnection(dataSource, (metaData, catalog, schema) -> {
            List<ColumnMeta> result = new ArrayList<>();
            try (ResultSet rs = metaData.getColumns(catalog, schema, table, "%")) {
                while (rs.next() && result.size() < MAX_COLUMNS) {
                    result.add(ColumnMeta.builder()
                            .columnName(rs.getString("COLUMN_NAME"))
                            .typeName(rs.getString("TYPE_NAME"))
                            .nullable(rs.getInt("NULLABLE") != DatabaseMetaData.columnNoNulls)
                            .remarks(rs.getString("REMARKS"))
                            .build());
                }
            }
            return result;
        });
    }

    private <T> T withConnection(ReportDataSource dataSource, MetadataAction<T> action) {
        Zssert.checkStringNotEmpty(dataSource.getDriverClass(), "数据源未配置 JDBC 驱动");
        Zssert.checkStringNotEmpty(dataSource.getJdbcUrl(), "数据源未配置 JDBC URL");

        int previousTimeout = DriverManager.getLoginTimeout();
        try {
            Class.forName(dataSource.getDriverClass());
            DriverManager.setLoginTimeout(LOGIN_TIMEOUT_SECONDS);
            try (Connection connection = DriverManager.getConnection(
                    dataSource.getJdbcUrl(),
                    StringUtils.trimToNull(dataSource.getUsername()),
                    dataSource.getPassword())) {
                return action.read(connection.getMetaData(), catalog(dataSource), schema(dataSource));
            }
        } catch (ClassNotFoundException e) {
            throw ResultCode.RUNTIME_EXCEPTION.toException(
                    "JDBC 驱动未引入: " + dataSource.getDriverClass(), e);
        } catch (SQLException e) {
            log.warn("读取数据源元数据失败, dataSource={}", dataSource.getCode(), e);
            throw ResultCode.RUNTIME_EXCEPTION.toException(
                    "读取数据源表结构失败: " + e.getMessage(), e);
        } finally {
            DriverManager.setLoginTimeout(previousTimeout);
        }
    }

    private String catalog(ReportDataSource dataSource) {
        return StringUtils.trimToNull(dataSource.getDatabaseName());
    }

    private String schema(ReportDataSource dataSource) {
        if (StringUtils.isNotBlank(dataSource.getSchemaName())) {
            return dataSource.getSchemaName().trim();
        }
        if (dataSource.getType() == null) {
            return null;
        }
        return switch (dataSource.getType()) {
            case POSTGRESQL -> "public";
            case ORACLE -> StringUtils.upperCase(dataSource.getUsername());
            case SQL_SERVER -> "dbo";
            default -> null;
        };
    }

    @FunctionalInterface
    private interface MetadataAction<T> {
        T read(DatabaseMetaData metaData, String catalog, String schema) throws SQLException;
    }
}
