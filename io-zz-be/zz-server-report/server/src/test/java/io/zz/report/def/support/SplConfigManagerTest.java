package io.zz.report.def.support;

import io.zz.report.def.dao.ReportDataSourceMapper;
import io.zz.report.def.entity.DataSourceType;
import io.zz.report.def.entity.ReportDataSource;
import io.zz.report.engine.SplProperties;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证数据库表里的数据源会被正确渲染成润乾可加载的外部配置。
 */
class SplConfigManagerTest {

    @Test
    void renderDataSourcesToRaqsoftConfig() throws Exception {
        ReportDataSource dataSource = ReportDataSource.builder()
                .code("pg_main")
                .name("主库")
                .type(DataSourceType.POSTGRESQL)
                .driverClass("org.postgresql.Driver")
                .jdbcUrl("jdbc:postgresql://127.0.0.1:5432/demo?ssl=true")
                .username("report")
                .password("p&<\"'")
                .build();
        ReportDataSourceMapper mapper = Mockito.mock(ReportDataSourceMapper.class);
        Mockito.when(mapper.selectList(Mockito.any())).thenReturn(List.of(dataSource));

        SplProperties properties = new SplProperties();
        properties.setSplPathList(List.of("/opt/io-zz/spl"));
        SplConfigManager manager = new SplConfigManager(mapper, properties);

        String path = manager.currentConfigPath();
        String xml = Files.readString(Path.of(path));

        assertTrue(xml.contains("<DB name=\"pg_main\">"));
        assertTrue(xml.contains("jdbc:postgresql://127.0.0.1:5432/demo?ssl=true"));
        // URL/口令里的 XML 特殊字符必须转义，否则驱动解析失败
        assertTrue(xml.contains("p&amp;&lt;&quot;&apos;"));
        assertTrue(xml.contains("<splPath>/opt/io-zz/spl</splPath>"));
        assertTrue(Files.exists(Path.of(path)));

        manager.invalidate();
        assertTrue(Files.exists(Path.of(manager.currentConfigPath())));
    }
}
