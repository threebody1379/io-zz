package io.zz.report.def;

import io.zz.report.def.entity.DataSourceType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataSourceTypeTest {

    @Test
    void buildMysqlUrl() {
        String url = DataSourceType.MYSQL.buildJdbcUrl("127.0.0.1", null, "demo");
        assertTrue(url.startsWith("jdbc:mysql://127.0.0.1:3306/demo"));
        assertTrue(url.contains("characterEncoding=utf8"));
    }

    @Test
    void buildPostgresqlUrl() {
        assertEquals("jdbc:postgresql://db.local:5433/report",
                DataSourceType.POSTGRESQL.buildJdbcUrl("db.local", 5433, "report"));
    }

    @Test
    void buildSqlServerUrl() {
        assertEquals("jdbc:sqlserver://db.local:1433;databaseName=report;encrypt=false",
                DataSourceType.SQL_SERVER.buildJdbcUrl("db.local", null, "report"));
    }

    @Test
    void otherTypeNeedsExplicitUrl() {
        assertNull(DataSourceType.OTHER.buildJdbcUrl("127.0.0.1", 3306, "demo"));
    }
}
