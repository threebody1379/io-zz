package io.zz.support.dao.mybatisplus.plugins;

import com.baomidou.mybatisplus.core.toolkit.PluginUtils;
import com.google.common.base.Strings;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.plugin.*;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;

import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Pattern;

@Intercepts({@Signature(type = StatementHandler.class, method = "prepare", args = {Connection.class, Integer.class}),
        @Signature(type = StatementHandler.class, method = "query", args = {Statement.class, ResultHandler.class})})
@Slf4j
@Getter
public class LimitInterceptor implements Interceptor {
    private Consumer<LimitContext> overflowConsumer;

    private final static Pattern pattern = Pattern.compile(".+\\s+limit\\s+.+", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private Integer limitSize;

    @Builder
    public LimitInterceptor(Consumer<LimitContext> overflowConsumer, Integer limitSize) {
        this.overflowConsumer = overflowConsumer;

        this.limitSize = Optional.ofNullable(limitSize).orElse(1021);
    }

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        StatementHandler statementHandler = PluginUtils.realTarget(invocation.getTarget());
        MetaObject metaObject = SystemMetaObject.forObject(statementHandler);
        MappedStatement mappedStatement = (MappedStatement) metaObject.getValue("delegate.mappedStatement");
        // 非查询，不处理
        if (!SqlCommandType.SELECT.equals(mappedStatement.getSqlCommandType())) {
            return invocation.proceed();
        }

        // sql语句中有limit的，不处理
        if (containsLimitSegment(metaObject)) {
            return invocation.proceed();
        }

        //如果拦截query方法, 则检查查询结果是否击穿数据库
        //如果拦截prepare方法, 则检查是否需要增加limit
        if ("query".equals(invocation.getMethod().getName())) {
            return doAlertIntercept(invocation, metaObject);
        } else if ("prepare".equals(invocation.getMethod().getName())) {
            return doLimitIntercept(invocation, metaObject);
        } else {
            return invocation.proceed();
        }
    }

    private Object doLimitIntercept(Invocation invocation, MetaObject metaObject) throws Throwable {
        RowBounds rowBounds = (RowBounds) metaObject.getValue("delegate.rowBounds");
        // 有RowBounds，且非默认RowBounds，不处理
        if (Objects.nonNull(rowBounds) && rowBounds != RowBounds.DEFAULT) {
            return invocation.proceed();
        }

        metaObject.setValue("delegate.rowBounds", new RowBounds(0, limitSize));
        metaObject.setValue("delegate.resultSetHandler.rowBounds", new RowBounds(0, limitSize));
        return invocation.proceed();
    }

    private Object doAlertIntercept(Invocation invocation, MetaObject metaObject) throws Throwable {
        Object result = invocation.proceed();
        if (result instanceof List) {
            int size = ((List) result).size();
            if (size == limitSize && Objects.nonNull(overflowConsumer)) {
                BoundSql boundSql = (BoundSql) metaObject.getValue("boundSql");
                overflowConsumer.accept(LimitContext.builder()
                        .limitSize(limitSize)
                        .sql(boundSql.getSql())
                        .build());
            }
        }
        return result;
    }

    private boolean containsLimitSegment(MetaObject metaObject) {
        BoundSql boundSql = (BoundSql) metaObject.getValue("boundSql");
        if (boundSql == null || Strings.isNullOrEmpty(boundSql.getSql())) {
            return false;
        }
        return pattern.matcher(boundSql.getSql()).matches();
    }

    @Override
    public Object plugin(Object target) {
        return target instanceof StatementHandler ? Plugin.wrap(target, this) : target;
    }

    @Getter
    @Builder
    @AllArgsConstructor
    public static class LimitContext {
        String sql;
        Integer limitSize;
    }

}