package io.zz.support.dao.mybatisplus.plugins.encrypt;

import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.update.Update;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.cache.CacheKey;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.ResultMap;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Plugin;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;

import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 敏感字段自动加解密拦截器：实体字段只要标注 {@link EncryptField} 即可，无需额外配置。
 * <ul>
 *     <li>写入/更新：{@code insert / updateById / update(entity, wrapper)} 的实体值、{@code wrapper.set(列, 值)} 的值，执行前加密，执行后还原明文；</li>
 *     <li>查询：{@code = / != / IN} 条件值（含分页 count）执行前加密、执行后还原，因此加密字段仍可等值检索；</li>
 *     <li>返回：查询结果实体中的加密字段自动解密为明文。</li>
 * </ul>
 * 已知限制（超出范围时保持原样，不会误加密）：
 * <ul>
 *     <li>不支持 {@code LIKE} 等模糊匹配（密文无法模糊匹配）；</li>
 *     <li>不支持 {@code wrapper.setSql("col = 'x'")} 这类直接拼 SQL 的写法；</li>
 *     <li>自定义 SQL 仅支持与实体属性同名的具名参数（如 {@code #{email}}）；</li>
 *     <li>结果映射为 VO/DTO/Map 时不做解密（只有实体上才有注解）。</li>
 * </ul>
 */
@Intercepts({
        @Signature(type = Executor.class, method = "update", args = {MappedStatement.class, Object.class}),
        @Signature(type = Executor.class, method = "query", args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class}),
        // MybatisPlusInterceptor 内部会直接调用 6 参 query，必须一并拦截，否则查询分支被绕过
        @Signature(type = Executor.class, method = "query", args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class, CacheKey.class, BoundSql.class}),
        @Signature(type = StatementHandler.class, method = "query", args = {Statement.class, ResultHandler.class})
})
@Slf4j
@RequiredArgsConstructor
public class EncryptInterceptor implements Interceptor {

    /**
     * Wrapper 的条件值存放位置：MP 生成的参数表达式形如 {@code #{ew.paramNameValuePairs.MPGENVAL1}}
     */
    private static final String PARAM_VALUE_HOLDER = "paramNameValuePairs";

    private static final Map<Class<?>, Optional<Class<?>>> MAPPER_ENTITY_CACHE = new ConcurrentHashMap<>(64);
    private static final Map<MappedStatement, Optional<Class<?>>> STATEMENT_ENTITY_CACHE = new ConcurrentHashMap<>(256);

    private final IEncryptor encryptor;

    /**
     * 嵌套执行保护：分页插件发起的 count 等内部查询会再次进入本拦截器，参数在外层已加密，不能二次加密
     */
    private final ThreadLocal<Boolean> encrypting = ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        Object target = invocation.getTarget();
        String methodName = invocation.getMethod().getName();
        if (target instanceof Executor) {
            if ("update".equals(methodName)) {
                return interceptWrite(invocation);
            }
            if ("query".equals(methodName)) {
                return interceptQuery(invocation);
            }
        }
        if (target instanceof StatementHandler && "query".equals(methodName)) {
            return interceptResult(invocation);
        }
        return invocation.proceed();
    }

    @Override
    public Object plugin(Object target) {
        return Plugin.wrap(target, this);
    }

    // ------------------------------------------------------------------ 写入 / 查询：参数加密

    private Object interceptWrite(Invocation invocation) throws Throwable {
        return proceedWithEncryptedParams(invocation, invocation.getArgs()[1], null);
    }

    private Object interceptQuery(Invocation invocation) throws Throwable {
        return proceedWithEncryptedParams(invocation, invocation.getArgs()[1], (MappedStatement) invocation.getArgs()[0]);
    }

    private Object proceedWithEncryptedParams(Invocation invocation, Object parameter,
                                              MappedStatement mappedStatement) throws Throwable {
        if (Boolean.TRUE.equals(encrypting.get())) {
            return invocation.proceed();
        }
        List<Restore> restorations = new ArrayList<>(4);
        encrypting.set(Boolean.TRUE);
        try {
            encryptParameter(parameter, mappedStatement, restorations, Collections.newSetFromMap(new IdentityHashMap<>()));
            return invocation.proceed();
        } finally {
            encrypting.remove();
            restore(restorations);
        }
    }

    private void encryptParameter(Object parameter, MappedStatement mappedStatement, List<Restore> restorations,
                                  Set<Object> visited) {
        if (parameter == null || !visited.add(parameter)) {
            return;
        }
        if (parameter instanceof Map<?, ?> parameterMap) {
            parameterMap.forEach((key, value) -> encryptParameter(value, mappedStatement, restorations, visited));
            encryptNamedParams(parameterMap, mappedStatement, restorations);
            return;
        }
        if (parameter instanceof AbstractWrapper<?, ?, ?> wrapper) {
            encryptWrapperParams(wrapper, mappedStatement, restorations);
            return;
        }
        encryptEntityFields(parameter, restorations);
    }

    /**
     * 实体字段加密：insert / update 的实体值
     */
    void encryptEntityFields(Object entity, List<Restore> restorations) {
        for (Field field : EncryptFieldMeta.encryptFields(entity.getClass())) {
            Object value = readField(field, entity);
            if (!(value instanceof String plain) || plain.isEmpty()) {
                continue;
            }
            String cipherText = encryptor.encrypt(plain);
            writeField(field, entity, cipherText);
            restorations.add(() -> writeField(field, entity, plain));
        }
    }

    /**
     * Wrapper 中的条件值加密：{@code eq / ne / in} 以及 {@code updateWrapper.set(列, 值)}
     */
    void encryptWrapperParams(AbstractWrapper<?, ?, ?> wrapper, MappedStatement mappedStatement,
                              List<Restore> restorations) {
        Class<?> entityClass = wrapper.getEntityClass();
        if (entityClass == null) {
            entityClass = resolveEntityClass(mappedStatement);
        }
        if (entityClass == null) {
            return;
        }
        Set<String> encryptColumns = EncryptFieldMeta.encryptColumns(entityClass);
        if (encryptColumns.isEmpty()) {
            return;
        }
        String segment = sqlSegmentOf(wrapper);
        // 密文无法模糊匹配、没有大小顺序，这类条件只能保持明文，结果必然查不到：显式告警而不是静默失败
        List<String> unsupported = EncryptParamParser.unsupportedConditions(segment, encryptColumns);
        if (!unsupported.isEmpty()) {
            log.warn("加密字段不支持该查询条件, 条件值不会被加密, 查询结果可能不符合预期. entity = {}, conditions = {}, sqlSegment = {}",
                    entityClass.getName(), unsupported, segment);
        }
        Map<String, List<String>> columnParams = EncryptParamParser.parse(segment);
        if (columnParams.isEmpty()) {
            return;
        }
        MetaObject metaObject = SystemMetaObject.forObject(wrapper);
        for (Map.Entry<String, List<String>> entry : columnParams.entrySet()) {
            if (!encryptColumns.contains(entry.getKey())) {
                continue;
            }
            for (String paramName : entry.getValue()) {
                String property = PARAM_VALUE_HOLDER + "." + paramName;
                Object value = readWrapperParam(metaObject, property);
                Object encrypted = encryptValue(value);
                if (encrypted == null || encrypted == value) {
                    continue;
                }
                metaObject.setValue(property, encrypted);
                restorations.add(() -> metaObject.setValue(property, value));
            }
        }
    }

    /**
     * 自定义 SQL 的具名参数加密：仅处理与加密字段同名的参数（如 {@code where email = #{email}}）
     */
    private void encryptNamedParams(Map<?, ?> parameterMap, MappedStatement mappedStatement, List<Restore> restorations) {
        Class<?> entityClass = resolveEntityClass(mappedStatement);
        if (entityClass == null) {
            return;
        }
        Set<String> properties = EncryptFieldMeta.encryptProperties(entityClass);
        if (properties.isEmpty()) {
            return;
        }
        for (Map.Entry<?, ?> entry : parameterMap.entrySet()) {
            if (!(entry.getKey() instanceof String name) || !properties.contains(name)) {
                continue;
            }
            if (!(entry.getValue() instanceof String plain) || plain.isEmpty()) {
                continue;
            }
            putParameter(parameterMap, name, encryptor.encrypt(plain));
            restorations.add(() -> putParameter(parameterMap, name, plain));
        }
    }

    private Object encryptValue(Object value) {
        if (value instanceof String plain) {
            return plain.isEmpty() ? value : encryptor.encrypt(plain);
        }
        if (value instanceof Collection<?> collection) {
            List<Object> encryptedValues = new ArrayList<>(collection.size());
            boolean changed = false;
            for (Object item : collection) {
                if (item instanceof String plain && !plain.isEmpty()) {
                    encryptedValues.add(encryptor.encrypt(plain));
                    changed = true;
                } else {
                    encryptedValues.add(item);
                }
            }
            return changed ? encryptedValues : value;
        }
        return value;
    }

    // ------------------------------------------------------------------ 返回：结果解密

    private Object interceptResult(Invocation invocation) throws Throwable {
        Object result = invocation.proceed();
        decryptResult(result);
        return result;
    }

    void decryptResult(Object result) {
        if (result instanceof List<?> list) {
            list.forEach(this::decryptObject);
            return;
        }
        decryptObject(result);
    }

    void decryptObject(Object entity) {
        if (entity == null) {
            return;
        }
        for (Field field : EncryptFieldMeta.encryptFields(entity.getClass())) {
            Object value = readField(field, entity);
            if (!(value instanceof String cipherText) || cipherText.isEmpty()) {
                continue;
            }
            try {
                writeField(field, entity, encryptor.decrypt(cipherText));
            } catch (Exception exception) {
                // 历史明文数据或密钥变更时解密失败：保留原值并告警，避免整表读不出来
                log.warn("加密字段解密失败, 保留原值. type = {}, field = {}", entity.getClass().getName(), field.getName(), exception);
            }
        }
    }

    // ------------------------------------------------------------------ 辅助

    /**
     * Wrapper 的条件片段 + set 片段：{@code where email = ?} / {@code set email = ?}
     */
    private static String sqlSegmentOf(AbstractWrapper<?, ?, ?> wrapper) {
        StringBuilder sql = new StringBuilder(wrapper.getSqlSegment());
        if (wrapper instanceof Update<?, ?> update) {
            String sqlSet = update.getSqlSet();
            if (sqlSet != null && !sqlSet.isBlank()) {
                sql.append(' ').append(sqlSet);
            }
        }
        return sql.toString();
    }

    private static Object readWrapperParam(MetaObject metaObject, String property) {
        try {
            return metaObject.getValue(property);
        } catch (Exception exception) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static void putParameter(Map<?, ?> parameterMap, String name, String value) {
        ((Map<String, Object>) parameterMap).put(name, value);
    }

    private static Object readField(Field field, Object target) {
        try {
            return field.get(target);
        } catch (IllegalAccessException exception) {
            throw new IllegalStateException("读取加密字段失败: " + field.getName(), exception);
        }
    }

    private static void writeField(Field field, Object target, String value) {
        try {
            field.set(target, value);
        } catch (IllegalAccessException exception) {
            throw new IllegalStateException("写入加密字段失败: " + field.getName(), exception);
        }
    }

    private static void restore(List<Restore> restorations) {
        for (Restore restoration : restorations) {
            try {
                restoration.restore();
            } catch (Exception exception) {
                log.warn("还原加密前的参数值失败", exception);
            }
        }
    }

    private static Class<?> resolveEntityClass(MappedStatement mappedStatement) {
        if (mappedStatement == null) {
            return null;
        }
        return STATEMENT_ENTITY_CACHE.computeIfAbsent(mappedStatement, EncryptInterceptor::findEntityClass).orElse(null);
    }

    private static Optional<Class<?>> findEntityClass(MappedStatement mappedStatement) {
        for (ResultMap resultMap : mappedStatement.getResultMaps()) {
            Class<?> type = resultMap.getType();
            if (type != null && TableInfoHelper.getTableInfo(type) != null) {
                return Optional.of(type);
            }
        }
        return Optional.ofNullable(resolveMapperEntityClass(mappedStatement));
    }

    /**
     * 兜底：count 等语句的结果类型不是实体，改从 Mapper 接口的 {@code BaseMapper<Xxx>} 泛型推导
     */
    private static Class<?> resolveMapperEntityClass(MappedStatement mappedStatement) {
        String statementId = mappedStatement.getId();
        int index = statementId.lastIndexOf('.');
        if (index <= 0) {
            return null;
        }
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        if (classLoader == null) {
            classLoader = EncryptInterceptor.class.getClassLoader();
        }
        try {
            Class<?> mapperClass = Class.forName(statementId.substring(0, index), true, classLoader);
            return MAPPER_ENTITY_CACHE.computeIfAbsent(mapperClass, EncryptInterceptor::findEntityClassFromMapper).orElse(null);
        } catch (ClassNotFoundException exception) {
            return null;
        }
    }

    private static Optional<Class<?>> findEntityClassFromMapper(Class<?> mapperClass) {
        for (Type type : genericInterfaces(mapperClass)) {
            if (type instanceof ParameterizedType parameterizedType
                    && BaseMapper.class.isAssignableFrom((Class<?>) parameterizedType.getRawType())) {
                Type argument = parameterizedType.getActualTypeArguments()[0];
                if (argument instanceof Class<?> entityClass) {
                    return Optional.of(entityClass);
                }
            }
        }
        return Optional.empty();
    }

    private static List<Type> genericInterfaces(Class<?> clazz) {
        List<Type> types = new ArrayList<>(Arrays.asList(clazz.getGenericInterfaces()));
        for (Class<?> anInterface : clazz.getInterfaces()) {
            types.addAll(genericInterfaces(anInterface));
        }
        return types;
    }

    @FunctionalInterface
    interface Restore {
        void restore() throws Exception;
    }
}
