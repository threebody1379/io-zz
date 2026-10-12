package io.zz.support.dao.mybatisplus.plugins.org;

import com.baomidou.mybatisplus.core.toolkit.PluginUtils;
import com.baomidou.mybatisplus.extension.plugins.inner.DataPermissionInterceptor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数据权限(组织隔离)行级拦截器, 由 {@link OrgDataIsolationHandler} 按数据范围注入过滤条件
 * (SELF 按 {@code creator_id}, 其余按 {@code org_id}).
 *
 * <p>SELECT 的注入发生在 {@code beforeQuery}(Executor 层), UPDATE/DELETE 发生在
 * {@code beforePrepare}(StatementHandler 层), 两处入口都需按注解放行. Mapper 方法标注
 * {@link IgnoreOrgDataSelect} 时跳过隔离; 上下文缺失或数据范围为 ALL 时同样不过滤.
 */
@Slf4j
public class OrgDataIsolationInterceptor extends DataPermissionInterceptor {

    /**
     * statementId(接口全限定名.方法名) -> 是否标注 @IgnoreOrgDataSelect
     */
    private final Map<String, Boolean> ignoreOrgDataCache = new ConcurrentHashMap<>();

    public OrgDataIsolationInterceptor() {
        this(new OrgDataIsolationHandler());
    }

    public OrgDataIsolationInterceptor(OrgDataIsolationHandler orgDataIsolationHandler) {
        super(orgDataIsolationHandler);
    }

    /**
     * 追加额外按 org_id 隔离的表(未注册实体的原生表等)
     *
     * @param tableNames 物理表名, 忽略大小写/反引号/库前缀
     * @return this
     */
    public OrgDataIsolationInterceptor addOrgTables(String... tableNames) {
        orgDataIsolationHandler().addOrgTables(Arrays.asList(tableNames));
        return this;
    }

    public OrgDataIsolationHandler orgDataIsolationHandler() {
        return (OrgDataIsolationHandler) getDataPermissionHandler();
    }

    @Override
    public void beforeQuery(Executor executor, MappedStatement ms, Object parameter,
                            RowBounds rowBounds, ResultHandler resultHandler, BoundSql boundSql) throws SQLException {
        if (isIgnoreOrgDataMethod(ms)) {
            return;
        }
        super.beforeQuery(executor, ms, parameter, rowBounds, resultHandler, boundSql);
    }

    @Override
    public void beforePrepare(StatementHandler statementHandler, Connection connection, Integer transactionTimeout) {
        if (isIgnoreOrgDataMethod(PluginUtils.mpStatementHandler(statementHandler).mappedStatement())) {
            return;
        }
        super.beforePrepare(statementHandler, connection, transactionTimeout);
    }

    private boolean isIgnoreOrgDataMethod(MappedStatement ms) {
        return ms != null && ignoreOrgDataCache.computeIfAbsent(ms.getId(), this::resolveIgnoreOrgDataSelect);
    }

    /**
     * 根据 statementId(接口全限定名.方法名) 反查 mapper 方法上是否标注 @IgnoreOrgDataSelect,
     * 结果按 statementId 缓存, 避免每次查询都走反射
     */
    private boolean resolveIgnoreOrgDataSelect(String statementId) {
        String mapperClassName = StringUtils.substringBeforeLast(statementId, ".");
        String methodName = StringUtils.substringAfterLast(statementId, ".");
        if (StringUtils.isAnyBlank(mapperClassName, methodName)) {
            return false;
        }
        try {
            return Arrays.stream(Class.forName(mapperClassName).getMethods())
                    .filter(method -> method.getName().equals(methodName))
                    .anyMatch(method -> method.isAnnotationPresent(IgnoreOrgDataSelect.class));
        } catch (ClassNotFoundException e) {
            log.warn("OrgDataIsolationInterceptor resolve ignore annotation failed, statementId = {}", statementId, e);
            return false;
        }
    }
}
