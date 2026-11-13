package io.zz.support.dao.mybatisplus.plugins.tenant;

import com.baomidou.mybatisplus.core.plugins.IgnoreStrategy;
import com.baomidou.mybatisplus.core.plugins.InterceptorIgnoreHelper;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.ParameterMapping;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.mapping.SqlSource;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 租户拦截器的放行判定：{@link IgnoreTenantSelect} 注解 与 MyBatis-Plus 原生 ThreadLocal
 * （{@link CrossTenantQuery} 用的 {@link InterceptorIgnoreHelper}）两种方式都应跳过租户过滤。
 */
class TenantInterceptorTest {

    @AfterEach
    void clearThreadLocal() {
        InterceptorIgnoreHelper.clearIgnoreStrategy();
    }

    private static MappedStatement ms(String statementId) {
        Configuration configuration = new Configuration();
        SqlSource sqlSource = parameterObject -> new BoundSql(
                configuration, "select 1", Collections.<ParameterMapping>emptyList(), parameterObject);
        return new MappedStatement.Builder(configuration, statementId, sqlSource, SqlCommandType.SELECT).build();
    }

    @Test
    void shouldIgnoreWhenThreadLocalTenantLineSet() {
        TenantInterceptor interceptor = new TenantInterceptor();
        MappedStatement statement = ms("io.zz.flow.instance.dao.InstanceMapper.selectList");
        InterceptorIgnoreHelper.handle(IgnoreStrategy.builder().tenantLine(true).build());
        assertTrue(interceptor.isIgnoreTenantMethod(statement));
    }

    @Test
    void shouldNotIgnoreNormalMethodWithoutAnnotation() {
        TenantInterceptor interceptor = new TenantInterceptor();
        // 不存在的类：注解分支 Class.forName 失败应回落为「不忽略」
        MappedStatement statement = ms("com.zz.nonexistent.NoSuchMapper.select");
        assertFalse(interceptor.isIgnoreTenantMethod(statement));
    }

    @Test
    void shouldIgnoreWhenMapperMethodAnnotated() {
        TenantInterceptor interceptor = new TenantInterceptor();
        // CrossTenantQueryTestMapper.count 标注了 @IgnoreTenantSelect
        MappedStatement statement = ms(
                "io.zz.support.dao.mybatisplus.plugins.tenant.CrossTenantQueryTestMapper.count");
        assertTrue(interceptor.isIgnoreTenantMethod(statement));
    }
}
