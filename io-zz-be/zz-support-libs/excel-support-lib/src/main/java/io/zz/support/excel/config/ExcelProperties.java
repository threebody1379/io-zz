package io.zz.support.excel.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import static io.zz.support.excel.config.ExcelProperties.PREFIX;

@ConfigurationProperties(prefix = PREFIX)
@Data
public class ExcelProperties {
    public static final String PREFIX = "io.zz.support.excel";

    /**
     * 框架总开关，默认开启
     */
    private boolean enabled = true;
}
