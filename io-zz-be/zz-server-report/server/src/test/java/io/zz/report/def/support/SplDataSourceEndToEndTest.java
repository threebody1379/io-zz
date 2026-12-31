package io.zz.report.def.support;

import io.zz.report.def.dao.ReportDataSourceMapper;
import io.zz.report.def.dsl.ReportDsl;
import io.zz.report.def.dsl.ReportDslTranslator;
import io.zz.report.def.entity.DataSourceType;
import io.zz.report.def.entity.ReportDataSource;
import io.zz.report.engine.SplEngine;
import io.zz.report.engine.SplProperties;
import io.zz.report.engine.SplResult;
import io.zz.support.common.json.JsonUtil;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 端到端验证：数据源表 → 动态 raqsoftConfig.xml → SPL connect("code") → 结果集。
 * 用 H2 内存库代替真实 MySQL/PG，不依赖外部环境。
 */
class SplDataSourceEndToEndTest {

    @Test
    void executeSplWithDatabaseMaintainedDataSource() {
        ReportDataSource dataSource = ReportDataSource.builder()
                .code("h2_ds")
                .name("H2 内存库")
                .type(DataSourceType.OTHER)
                .driverClass("org.h2.Driver")
                .jdbcUrl("jdbc:h2:mem:report_ds;DB_CLOSE_DELAY=-1")
                .username("sa")
                .password("")
                .build();
        ReportDataSourceMapper mapper = Mockito.mock(ReportDataSourceMapper.class);
        Mockito.when(mapper.selectList(Mockito.any())).thenReturn(List.of(dataSource));

        SplProperties properties = new SplProperties();
        SplConfigManager configManager = new SplConfigManager(mapper, properties);
        SplEngine engine = new SplEngine(properties);

        SplResult result = engine.execute("=connect(\"h2_ds\").query(\"select 1 as v\")", List.of(), 10,
                configManager.currentConfigPath());

        assertEquals(1, result.getRowCount());
        assertEquals(1, result.getColumns().size());
    }

    @Test
    void executeListDslAgainstH2() throws Exception {
        String jdbcUrl = "jdbc:h2:mem:report_dsl;DB_CLOSE_DELAY=-1";
        try (Connection connection = DriverManager.getConnection(jdbcUrl, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("create table t_order (id int, dept_id varchar(16), amount decimal(10,2))");
            statement.execute("insert into t_order values (1, 'A', 10.5), (2, 'A', 20.5), (3, 'B', 5)");
        }

        ReportDataSource dataSource = ReportDataSource.builder()
                .code("h2_dsl")
                .name("H2 DSL 库")
                .type(DataSourceType.OTHER)
                .driverClass("org.h2.Driver")
                .jdbcUrl(jdbcUrl)
                .username("sa")
                .password("")
                .build();
        ReportDataSourceMapper mapper = Mockito.mock(ReportDataSourceMapper.class);
        Mockito.when(mapper.selectList(Mockito.any())).thenReturn(List.of(dataSource));

        SplProperties properties = new SplProperties();
        SplConfigManager configManager = new SplConfigManager(mapper, properties);
        SplEngine engine = new SplEngine(properties);

        ReportDsl dsl = JsonUtil.toObject("""
                {
                  "dataSource": "h2_dsl",
                  "table": "t_order",
                  "fields": [
                    {"column": "dept_id", "alias": "deptId"},
                    {"column": "amount", "alias": "total", "agg": "SUM"}
                  ],
                  "groupBy": [{"field": "dept_id"}],
                  "orderBy": [{"field": "total", "direction": "DESC"}],
                  "limit": 10
                }
                """, ReportDsl.class);
        String spl = new ReportDslTranslator().translate(dsl, Map.of());

        SplResult result = engine.execute(spl, List.of(), 100, configManager.currentConfigPath());

        assertEquals(2, result.getRowCount());
        assertEquals(2, result.getColumns().size());
        assertEquals("A", result.getRows().get(0).values().iterator().next());
    }
}
