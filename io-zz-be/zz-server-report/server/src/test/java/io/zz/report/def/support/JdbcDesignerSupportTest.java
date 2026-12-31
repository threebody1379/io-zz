package io.zz.report.def.support;

import io.zz.report.def.dsl.ReportDsl;
import io.zz.report.def.dsl.ReportDslTranslator;
import io.zz.report.def.entity.DataSourceType;
import io.zz.report.def.entity.ReportDataSource;
import io.zz.report.engine.SplResult;
import io.zz.support.common.json.JsonUtil;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用 H2 内存库验证设计器的元数据读取与实时预览，不依赖外部数据库。
 */
class JdbcDesignerSupportTest {

    private static final String URL = "jdbc:h2:mem:report_designer;DB_CLOSE_DELAY=-1";

    private final JdbcMetadataReader metadataReader = new JdbcMetadataReader();

    private final JdbcQueryExecutor queryExecutor = new JdbcQueryExecutor();

    private final ReportDslTranslator translator = new ReportDslTranslator();

    @BeforeAll
    static void prepareData() throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("create table t_order (id bigint primary key, dept_name varchar(32),"
                    + " amount decimal(12,2))");
            statement.execute("insert into t_order values (1, 'A', 10.5), (2, 'B', 20)");
        }
    }

    @Test
    void listTablesAndColumns() {
        List<TableMeta> tables = metadataReader.listTables(dataSource());
        String tableName = tables.stream()
                .map(TableMeta::getTableName)
                .filter(name -> "T_ORDER".equalsIgnoreCase(name))
                .findFirst()
                .orElseThrow();

        List<ColumnMeta> columns = metadataReader.listColumns(dataSource(), tableName);
        assertTrue(columns.stream().anyMatch(column -> "AMOUNT".equalsIgnoreCase(column.getColumnName())));
        assertTrue(columns.stream()
                .filter(column -> "AMOUNT".equalsIgnoreCase(column.getColumnName()))
                .allMatch(column -> Boolean.TRUE.equals(column.getNullable())));
    }

    @Test
    void previewByDsl() {
        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "table": "t_order",
                  "fields": [{"column": "id", "alias": "orderId"}, {"column": "amount"}],
                  "where": {"nodes": [{"filter": {"field": "amount", "op": "GE", "param": "minAmount"}}]},
                  "orderBy": [{"field": "id", "direction": "ASC"}]
                }
                """, ReportDsl.class);

        // 参数未传值：条件跳过，返回全量 2 行
        SplResult all = queryExecutor.execute(dataSource(), translator.toPreviewSql(dsl, Map.of()), 100);
        assertEquals(2, all.getRowCount());
        assertEquals(2, all.getColumns().size());

        // 参数传值：条件生效
        SplResult filtered = queryExecutor.execute(dataSource(),
                translator.toPreviewSql(dsl, Map.of("minAmount", 15)), 100);
        assertEquals(1, filtered.getRowCount());
        assertTrue(filtered.getRows().get(0).values().stream()
                .anyMatch(value -> value instanceof Number number && number.longValue() == 2L));
    }

    private ReportDataSource dataSource() {
        return ReportDataSource.builder()
                .code("h2_designer")
                .type(DataSourceType.OTHER)
                .driverClass("org.h2.Driver")
                .jdbcUrl(URL)
                .username("sa")
                .password("")
                .build();
    }
}
