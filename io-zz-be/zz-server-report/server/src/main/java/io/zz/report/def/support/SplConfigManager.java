package io.zz.report.def.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.report.def.dao.ReportDataSourceMapper;
import io.zz.report.def.entity.ReportDataSource;
import io.zz.report.engine.SplProperties;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.isolation.TenantDataIsolation;
import io.zz.support.dao.mybatisplus.plugins.tenant.TenantHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 把 {@code report_datasource} 中启用的数据源渲染成润乾 SPL 的外部配置文件（raqsoftConfig.xml），
 * SplEngine 通过 {@code jdbc:esproc:local://?config=<path>} 加载，SPL 里即可 {@code connect("code")}。
 * <p>
 * 配置按租户隔离缓存（数据源表本身有 tenant_id），带 5 秒 TTL；
 * 数据源维护后由 Service 调 {@link #invalidate()} 立即失效；多实例部署时各实例独立生成。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SplConfigManager {

    private static final long CACHE_TTL_MILLIS = 5_000L;

    private static final int MAX_DATASOURCES = 1000;

    private final ReportDataSourceMapper dataSourceMapper;

    private final SplProperties properties;

    /** key = tenantId，避免不同租户在缓存有效期内串用数据源配置 */
    private final Map<Long, CachedConfig> cache = new ConcurrentHashMap<>();

    /**
     * 当前租户生效的外部配置文件绝对路径；生成失败会抛运行时异常，避免用空配置静默跑错库。
     */
    public String currentConfigPath() {
        if (!properties.isUseDatabaseConfig()) {
            return null;
        }
        Long tenantId = currentTenantId();
        CachedConfig snapshot = cache.get(tenantId);
        if (usable(snapshot)) {
            return snapshot.path();
        }
        synchronized (this) {
            snapshot = cache.get(tenantId);
            if (usable(snapshot)) {
                return snapshot.path();
            }
            List<ReportDataSource> dataSources = dataSourceMapper.selectList(
                    Wrappers.<ReportDataSource>lambdaQuery()
                            .eq(ReportDataSource::getStatus, EnableEnum.ENABLE)
                            .last("limit " + MAX_DATASOURCES));
            String xml = buildXml(dataSources);
            String hash = sha256(xml);
            if (snapshot != null && hash.equals(snapshot.hash()) && Files.exists(Path.of(snapshot.path()))) {
                cache.put(tenantId, new CachedConfig(hash, snapshot.path(), System.currentTimeMillis()));
                return snapshot.path();
            }
            String path = writeConfig(xml);
            if (snapshot != null) {
                deleteQuietly(snapshot.path());
            }
            cache.put(tenantId, new CachedConfig(hash, path, System.currentTimeMillis()));
            log.info("SPL 数据源配置已刷新: tenantId={}, file={}, dataSourceCount={}",
                    tenantId, path, dataSources.size());
            return path;
        }
    }

    /**
     * 数据源新增/修改/删除后调用，清掉所有租户缓存，下一次执行 SPL 时重新生成。
     */
    public void invalidate() {
        cache.clear();
    }

    private Long currentTenantId() {
        TenantDataIsolation tenant = DataIsolationContext.getTenant();
        return tenant == null ? TenantHandler.SYS_TENANT : tenant.getTenantId();
    }

    private boolean usable(CachedConfig snapshot) {
        return snapshot != null
                && System.currentTimeMillis() - snapshot.loadedAt() < CACHE_TTL_MILLIS
                && Files.exists(Path.of(snapshot.path()));
    }

    private String buildXml(List<ReportDataSource> dataSources) {
        StringBuilder xml = new StringBuilder(512);
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                .append("<Config Version=\"2\">\n")
                .append("    <Runtime>\n")
                .append("        <charSet>UTF-8</charSet>\n");

        if (!properties.getSplPathList().isEmpty()) {
            xml.append("        <splPathList>\n");
            properties.getSplPathList().forEach(path -> xml.append("            <splPath>")
                    .append(escapeXml(path)).append("</splPath>\n"));
            xml.append("        </splPathList>\n");
        }

        xml.append("        <DBList>\n");
        for (ReportDataSource dataSource : dataSources) {
            if (dataSource.getDriverClass() == null || dataSource.getJdbcUrl() == null) {
                log.warn("数据源[{}]缺少 driverClass / jdbcUrl，已跳过 SPL 配置生成", dataSource.getCode());
                continue;
            }
            xml.append("            <DB name=\"").append(escapeXml(dataSource.getCode())).append("\">\n")
                    .append(property("driver", dataSource.getDriverClass()))
                    .append(property("url", dataSource.getJdbcUrl()))
                    .append(property("user", dataSource.getUsername()))
                    .append(property("password", dataSource.getPassword()))
                    .append("                <property name=\"batchSize\" value=\"1000\"/>\n")
                    .append("                <property name=\"autoConnect\" value=\"false\"/>\n")
                    .append("            </DB>\n");
        }
        xml.append("        </DBList>\n")
                .append("    </Runtime>\n")
                .append("</Config>\n");
        return xml.toString();
    }

    private String property(String name, String value) {
        return "                <property name=\"" + name + "\" value=\"" + escapeXml(value) + "\"/>\n";
    }

    private String writeConfig(String xml) {
        try {
            Path file = Files.createTempFile("io-zz-report-raqsoft-", ".xml");
            Files.writeString(file, xml, StandardCharsets.UTF_8);
            try {
                Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException e) {
                log.debug("当前文件系统不支持 POSIX 权限，跳过配置文件权限设置: {}", file);
            }
            file.toFile().deleteOnExit();
            return file.toAbsolutePath().toString();
        } catch (IOException e) {
            throw new IllegalStateException("生成 SPL 数据源配置失败: " + e.getMessage(), e);
        }
    }

    private void deleteQuietly(String path) {
        try {
            Files.deleteIfExists(Path.of(path));
        } catch (IOException e) {
            log.debug("删除旧 SPL 配置文件失败: {}", path, e);
        }
    }

    private String sha256(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private String escapeXml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    private record CachedConfig(String hash, String path, long loadedAt) {
    }
}
