package io.zz.report.def.support;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 数据源连接测试结果：连接失败也属于正常业务结果，不抛异常。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DataSourceTestResult {

    private boolean success;

    private String message;

    private long elapsedMillis;

    private String productName;

    private String productVersion;

    /** 实际使用的 JDBC URL（已屏蔽 password 参数） */
    private String jdbcUrl;

    private String driverClass;
}
