package io.zz.report.engine;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.InvocationTargetException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * 润乾 SPL 计算引擎封装。
 * <p>
 * 只通过标准 java.sql API 调用 esproc JDBC 驱动，不 import 引擎内部类，
 * 避免把商业引擎的具体 API 扩散到业务层。支持两类 SPL：
 * <ul>
 *     <li>SPL 表达式：{@code =to(1,10).new(~:id, ~*~:square)}，参数按 {@code ?} 出现顺序绑定；</li>
 *     <li>脚本调用：{@code call sales.dfx(?,?)}，脚本目录由 raqsoftConfig.xml 的 splPathList 配置。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SplEngine {

    private final SplProperties properties;

    public SplResult execute(String spl, List<Object> params, Integer limitSize) {
        return execute(spl, params, limitSize, null);
    }

    /**
     * @param configPath 外部数据源配置文件（由 def 模块按 report_datasource 表生成），为空则用 URL 自身配置
     */
    public SplResult execute(String spl, List<Object> params, Integer limitSize, String configPath) {
        Zssert.check(properties.isEnabled(), ResultCode.RUNTIME_EXCEPTION, "SPL 计算引擎未启用");
        Zssert.checkStringNotEmpty(spl, "SPL 脚本不能为空");
        int maxRows = resolveMaxRows(limitSize);
        long start = System.currentTimeMillis();

        try {
            // esproc 的 local 连接是进程内计算上下文，每次执行独立开关，不复用连接；
            // 同时每次新建驱动实例，避免驱动内部缓存上一份数据源配置（多租户/配置刷新必需）
            try (Connection connection = openConnection(configPath)) {
                try (PreparedStatement statement = prepare(connection, spl)) {
                    statement.setQueryTimeout(properties.getQueryTimeoutSeconds());
                    statement.setMaxRows(maxRows);
                    bind(statement, params);
                    try (ResultSet rs = statement.executeQuery()) {
                        SplResult result = ResultSetConverter.read(rs, maxRows);
                        result.setElapsedMillis(System.currentTimeMillis() - start);
                        return result;
                    }
                }
            }
        } catch (SQLException e) {
            log.error("SPL 执行失败, spl={}", spl, e);
            throw ResultCode.RUNTIME_EXCEPTION.toException("SPL 执行失败: " + e.getMessage(), e);
        }
    }

    /**
     * 数据库表维护的数据源通过外部配置文件交给驱动；没有配置文件时沿用 URL 自身配置。
     */
    private String resolveUrl(String configPath) {
        if (!properties.isUseDatabaseConfig() || !StringUtils.hasText(configPath)) {
            return properties.getUrl();
        }
        String separator = properties.getUrl().contains("?") ? "&" : "?";
        return properties.getUrl() + separator + "config=" + configPath;
    }

    /**
     * 每次执行新建一个驱动实例再连接：DriverManager 会复用驱动实例里缓存的数据源配置，
     * 数据源表变更或多租户切换时会读到旧配置，因此不能走 DriverManager。
     * 反射调用 java.sql.Driver 标准方法，业务代码不 import 润乾内部类。
     */
    private Connection openConnection(String configPath) throws SQLException {
        String url = resolveUrl(configPath);
        try {
            Class<?> driverClass = Class.forName(properties.getDriverClass());
            Object driver = driverClass.getDeclaredConstructor().newInstance();
            return (Connection) driverClass.getMethod("connect", String.class, Properties.class)
                    .invoke(driver, url, new Properties());
        } catch (ClassNotFoundException | NoSuchMethodException | InstantiationException | IllegalAccessException e) {
            throw new SQLException("初始化 SPL 驱动失败: " + e.getMessage(), e);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof SQLException sqlException) {
                throw sqlException;
            }
            throw new SQLException("SPL 驱动连接失败: " + cause.getMessage(), cause);
        }
    }

    private PreparedStatement prepare(Connection connection, String spl) throws SQLException {
        String trimmed = spl.trim().toLowerCase(Locale.ROOT);
        // 脚本文件调用必须由 CallableStatement 解析，SPL 表达式用普通 PreparedStatement
        return trimmed.startsWith("call ")
                ? connection.prepareCall(spl)
                : connection.prepareStatement(spl);
    }

    private void bind(PreparedStatement statement, List<Object> params) throws SQLException {
        if (CollectionUtils.isEmpty(params)) {
            return;
        }
        for (int i = 0; i < params.size(); i++) {
            statement.setObject(i + 1, params.get(i));
        }
    }

    private int resolveMaxRows(Integer limitSize) {
        int limit = limitSize == null
                ? properties.getMaxRows()
                : Math.min(limitSize, properties.getMaxRows());
        Zssert.check(limit > 0, ResultCode.INVALID_PARAMS, "limitSize 必须大于 0");
        return limit;
    }
}
