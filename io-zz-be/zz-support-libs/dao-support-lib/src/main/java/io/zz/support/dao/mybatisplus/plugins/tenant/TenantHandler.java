package io.zz.support.dao.mybatisplus.plugins.tenant;

import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.isolation.TenantDataIsolation;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import org.apache.commons.lang3.StringUtils;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class TenantHandler implements TenantLineHandler {

    public static Long SYS_TENANT = -1L;

    private static final String TENANT_ID_COLUMN = "tenant_id";
    private static final String TENANT_ID_PROPERTY = "tenantId";

    /**
     * 表名 -> 是否跳过租户隔离（懒加载缓存，与 OrgDataIsolationHandler 判定方式一致）。
     * <p>
     * 实体不含 tenantId 字段（表无 tenant_id 列）时必须跳过：否则拦截器注入 tenant_id 会导致 SQL 报列不存在。
     * 这类表即全局共享数据（如 config 配置中心），新增无需再改此处。
     */
    private final Map<String, Boolean> ignoreTableCache = new ConcurrentHashMap<>();

    @Override
    public Expression getTenantId() {
        TenantDataIsolation meta = DataIsolationContext.getTenant();
        if (meta == null) {
            return new LongValue(SYS_TENANT);
        }
        Long tenantId = meta.getTenantId();
        return new LongValue(tenantId);
    }

    @Override
    public boolean ignoreTable(String tableName) {
        String name = normalizeTableName(tableName);
        if (StringUtils.isBlank(name)) {
            return false;
        }
        Boolean cached = ignoreTableCache.get(name);
        if (cached != null) {
            return cached;
        }
        TableInfo tableInfo = TableInfoHelper.getTableInfos().stream()
                .filter(e -> name.equals(normalizeTableName(e.getTableName())))
                .findFirst().orElse(null);
        // 未注册实体（原生 SQL 表）无法判定：不缓存，保持既有行为，等实体注册后再判定
        if (tableInfo == null) {
            return false;
        }
        boolean ignore = !hasTenantIdColumn(tableInfo);
        ignoreTableCache.put(name, ignore);
        return ignore;
    }

    private static boolean hasTenantIdColumn(TableInfo tableInfo) {
        return tableInfo.getFieldList().stream()
                .anyMatch(field -> TENANT_ID_PROPERTY.equals(field.getProperty())
                        || TENANT_ID_COLUMN.equalsIgnoreCase(field.getColumn()));
    }

    /**
     * 规范化表名：去除空白与反引号、去掉库前缀、统一小写，便于与 TableInfo 表名匹配。
     */
    private static String normalizeTableName(String tableName) {
        if (tableName == null) {
            return null;
        }
        String name = StringUtils.removeStart(StringUtils.removeEnd(tableName.trim(), "`"), "`");
        return name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }
}
