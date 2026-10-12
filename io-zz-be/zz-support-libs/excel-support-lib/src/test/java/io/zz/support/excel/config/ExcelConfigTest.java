package io.zz.support.excel.config;

import io.zz.support.excel.exportor.ExporterBuilder;
import io.zz.support.excel.exportor.impl.ExporterBuilderImpl;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExcelConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ExcelConfig.class));

    @Test
    void shouldAutoConfigureExporterBuilder() {
        runner.run(context -> {
            ExporterBuilder builder = context.getBean(ExporterBuilder.class);
            assertInstanceOf(ExporterBuilderImpl.class, builder);
            assertTrue(context.getBean(ExcelProperties.class).isEnabled());
        });
    }

    @Test
    void shouldBackOffWhenDisabled() {
        runner.withPropertyValues(ExcelProperties.PREFIX + ".enabled=false")
                .run(context -> assertNull(context.getBeanProvider(ExporterBuilder.class).getIfAvailable()));
    }

    @Test
    void shouldBackOffWhenUserProvidesOwnBean() {
        runner.withBean(ExporterBuilder.class, () -> meta -> null)
                .run(context -> assertEquals(1, context.getBeansOfType(ExporterBuilder.class).size()));
    }
}
