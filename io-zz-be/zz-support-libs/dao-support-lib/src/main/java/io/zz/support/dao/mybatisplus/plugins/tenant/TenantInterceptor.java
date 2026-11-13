package io.zz.support.dao.mybatisplus.plugins.tenant;

import com.baomidou.mybatisplus.core.plugins.InterceptorIgnoreHelper;
import com.baomidou.mybatisplus.core.toolkit.PluginUtils;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 多租户行级拦截器. Mapper 方法标注了 {@link IgnoreTenantSelect} 时, 该查询直接跳过租户过滤.
 *
 * <p>说明: MyBatis-Plus 3.5.x 中 select 的租户注入发生在 {@code beforeQuery}(Executor 层) 与
 * {@code beforePrepare}(StatementHandler 层, 兜底重复解析) 两处, 因此两处入口都需要按注解放行.
 */
@Slf4j
public class TenantInterceptor extends TenantLineInnerInterceptor {

    /**
     * statementId(接口全限定名.方法名) -> 是否标注了 @IgnoreTenantSelect
     */
    private final Map<String, Boolean> ignoreTenantCache = new ConcurrentHashMap<>();

    @Override
    public void beforeQuery(Executor executor, MappedStatement ms, Object parameter,
                            RowBounds rowBounds, ResultHandler resultHandler, BoundSql boundSql) {
        if (isIgnoreTenantMethod(ms)) {
            return;
        }
        super.beforeQuery(executor, ms, parameter, rowBounds, resultHandler, boundSql);
    }

    @Override
    public void beforePrepare(StatementHandler statementHandler, Connection connection, Integer transactionTimeout) {
        if (isIgnoreTenantMethod(PluginUtils.mpStatementHandler(statementHandler).mappedStatement())) {
            return;
        }
        super.beforePrepare(statementHandler, connection, transactionTimeout);
    }

    /**
     * 判断当前执行的 mapper 方法是否标注 @IgnoreTenantSelect, 标注则跳过租户隔离
     */
    boolean isIgnoreTenantMethod(MappedStatement ms) {
        if (ms == null) {
            return false;
        }
        // 兼容 MyBatis-Plus 原生的 ThreadLocal 忽略机制（如 CrossTenantQuery 临时跨租户查询）：该策略对所有
        // statement 生效，命中即跳过租户过滤，与下面的 @IgnoreTenantSelect 注解并存、互不冲突
        if (InterceptorIgnoreHelper.willIgnoreTenantLine(ms.getId())) {
            return true;
        }
        String statementId = ms.getId();
        return ignoreTenantCache.computeIfAbsent(statementId, this::resolveIgnoreTenantSelect);
    }

    /**
     * 根据 statementId(接口全限定名.方法名) 反查 mapper 方法上是否标注 @IgnoreTenantSelect.
     * 结果按 statementId 缓存, 避免每次查询都走反射.
     */
    private boolean resolveIgnoreTenantSelect(String statementId) {
        int lastDot = statementId.lastIndexOf('.');
        if (lastDot <= 0 || lastDot == statementId.length() - 1) {
            return false;
        }
        String mapperClassName = statementId.substring(0, lastDot);
        String methodName = statementId.substring(lastDot + 1);
        try {
            for (Method method : Class.forName(mapperClassName).getMethods()) {
                if (method.getName().equals(methodName) && method.isAnnotationPresent(IgnoreTenantSelect.class)) {
                    return true;
                }
            }
        } catch (ClassNotFoundException e) {
            log.warn("TenantInterceptor ignore tenant check failed, statementId = {}", statementId, e);
        }
        return false;
    }
}
