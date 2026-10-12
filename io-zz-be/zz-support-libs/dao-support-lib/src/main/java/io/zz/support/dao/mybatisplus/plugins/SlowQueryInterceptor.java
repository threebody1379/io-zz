package io.zz.support.dao.mybatisplus.plugins;

import com.baomidou.mybatisplus.core.toolkit.PluginUtils;
import com.google.common.base.Stopwatch;
import com.zaxxer.hikari.pool.HikariProxyPreparedStatement;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.plugin.*;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.apache.ibatis.session.ResultHandler;

import java.lang.reflect.Proxy;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * 满查询告警的拦截器. 如果sql执行时间超过限制. 则调用Consumer触发告警或日志
 */
@Intercepts({
        @Signature(type = StatementHandler.class, method = "query", args = {Statement.class, ResultHandler.class}),
        @Signature(type = StatementHandler.class, method = "update", args = {Statement.class}),
        @Signature(type = StatementHandler.class, method = "batch", args = {Statement.class})
})
@Slf4j
@Getter
public class SlowQueryInterceptor implements Interceptor {
    private static final long DEFAULT_ALERT_THRESHOLD_MILLIS = TimeUnit.SECONDS.toMillis(10);
    private Long threshold;
    private Consumer<SlowQueryContext> slowQueryConsumer;

    @Builder
    public SlowQueryInterceptor(Long threshold, Consumer<SlowQueryContext> slowQueryConsumer) {
        this.slowQueryConsumer = slowQueryConsumer;
        this.threshold = Optional.ofNullable(threshold).orElse(DEFAULT_ALERT_THRESHOLD_MILLIS);
    }

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        Stopwatch stopwatch = Stopwatch.createStarted();
        Object proceed = invocation.proceed();
        long timeCost = stopwatch.stop().elapsed(TimeUnit.MILLISECONDS);
        try {
            if (slowQueryConsumer != null && timeCost > threshold) {
                String sql = getSql(invocation);
                SlowQueryContext context = SlowQueryContext.builder()
                        .sql(sql)
                        .threshold(threshold)
                        .timeCost(timeCost)
                        .build();

                log.warn("sql slow query, timeCost = {}, sql = {}", context.getTimeCost(), context.getSql());
                slowQueryConsumer.accept(context);
            }
        } catch (Exception exception) {
            log.warn("push slow query alert error, timeCost = {}", timeCost, exception);
            //ignore
        }
        return proceed;
    }

    private String getSql(Invocation invocation) throws SQLException {
        Statement statement;
        Object firstArg = invocation.getArgs()[0];
        if (Proxy.isProxyClass(firstArg.getClass())) {
            statement = (Statement) SystemMetaObject.forObject(firstArg).getValue("h.statement");
        } else {
            statement = (Statement) firstArg;
        }

        //优先输出带参数的sql
        if (HikariProxyPreparedStatement.class.isAssignableFrom(statement.getClass())) {
            HikariProxyPreparedStatement preparedStatement = (HikariProxyPreparedStatement) statement;
            return preparedStatement.toString();
        }

        //如果不是HikariProxyPreparedStatement的. 直接输出boundSql
        StatementHandler statementHandler = PluginUtils.realTarget(invocation.getTarget());
        MetaObject metaObject = SystemMetaObject.forObject(statementHandler);
        BoundSql boundSql = (BoundSql) metaObject.getValue("boundSql");
        return boundSql.getSql();
    }

    @Override
    public Object plugin(Object target) {
        return target instanceof StatementHandler ? Plugin.wrap(target, this) : target;
    }

    @Getter
    @Builder
    @AllArgsConstructor
    public static class SlowQueryContext {
        String sql;
        Long timeCost;
        Long threshold;
    }
}