package io.zz.report.engine;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 润乾 SPL 计算引擎连接参数。
 * <p>
 * 引擎走 esproc 自带的 JDBC 驱动（本地进程内计算），不是业务 MySQL 连接；
 * 业务库连接优先由数据库表 report_datasource 动态生成（见 SplConfigManager），
 * 也可以用 classpath 的 raqsoftConfig.xml 固定配置（useDatabaseConfig=false）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "io.zz.report.spl")
public class SplProperties {

    /** 引擎总开关：关闭后所有执行请求直接失败（便于未授权/未部署环境显式停用） */
    private boolean enabled = true;

    /** esproc JDBC 驱动类名 */
    private String driverClass = "com.esproc.jdbc.InternalDriver";

    /** esproc JDBC 连接串：local 表示与业务服务同进程内计算 */
    private String url = "jdbc:esproc:local://";

    /**
     * 是否把 report_datasource 表里启用的数据源注入 SPL 配置（生成外部 raqsoftConfig.xml）。
     * false 时退回 classpath 根目录的 raqsoftConfig.xml。
     */
    private boolean useDatabaseConfig = true;

    /** dfx / splx 脚本目录，写入动态生成的 splPathList */
    private List<String> splPathList = new ArrayList<>();

    /** 单次 SPL 执行超时（秒） */
    private int queryTimeoutSeconds = 60;

    /** 单次执行返回的最大行数（请求可缩小，不可放大） */
    private int maxRows = 10000;
}
