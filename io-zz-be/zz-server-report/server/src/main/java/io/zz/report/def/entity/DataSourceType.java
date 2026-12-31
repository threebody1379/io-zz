package io.zz.report.def.entity;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.apache.commons.lang3.StringUtils;

/**
 * 报表数据源类型：负责默认驱动、默认端口、JDBC URL 模板与连接测试语句。
 * <p>
 * 驱动是否在 classpath 由运行环境决定：MYSQL 随服务内置，POSTGRESQL 已显式引入；
 * ORACLE / SQL_SERVER / CLICKHOUSE / MARIADB 等按需把对应 JDBC 驱动加入 pom 即可，
 * 未引入时连接测试会返回“驱动类未找到”，不影响数据源配置的维护。
 */
@Getter
@AllArgsConstructor
public enum DataSourceType {

    MYSQL("MySQL", "com.mysql.cj.jdbc.Driver", 3306, "jdbc:mysql://%s:%d/%s", "select 1"),
    POSTGRESQL("PostgreSQL", "org.postgresql.Driver", 5432, "jdbc:postgresql://%s:%d/%s", "select 1"),
    MARIADB("MariaDB", "org.mariadb.jdbc.Driver", 3306, "jdbc:mariadb://%s:%d/%s", "select 1"),
    ORACLE("Oracle", "oracle.jdbc.OracleDriver", 1521, "jdbc:oracle:thin:@//%s:%d/%s", "select 1 from dual"),
    SQL_SERVER("SQL Server", "com.microsoft.sqlserver.jdbc.SQLServerDriver", 1433,
            "jdbc:sqlserver://%s:%d;databaseName=%s;encrypt=false", "select 1"),
    CLICKHOUSE("ClickHouse", "com.clickhouse.jdbc.ClickHouseDriver", 8123, "jdbc:clickhouse://%s:%d/%s", "select 1"),
    /** 其他 JDBC 驱动：必须自行填写 jdbcUrl 与 driverClass */
    OTHER("其他", null, 0, null, "select 1"),
    ;

    private final String desc;
    private final String driverClass;
    private final int defaultPort;
    private final String urlTemplate;
    private final String testQuery;

    /**
     * 按类型拼 JDBC URL；host 为空或 OTHER 返回 null，由调用方要求显式填 jdbcUrl。
     */
    public String buildJdbcUrl(String host, Integer port, String databaseName) {
        if (this == OTHER || StringUtils.isBlank(host) || StringUtils.isBlank(urlTemplate)) {
            return null;
        }
        int actualPort = port == null || port <= 0 ? defaultPort : port;
        String url = String.format(urlTemplate, host.trim(), actualPort, StringUtils.trimToEmpty(databaseName));
        if (this == MYSQL || this == MARIADB) {
            // 与业务库连接串保持一致，避免中文乱码/时区偏移
            url = url + "?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai";
        }
        return url;
    }
}
