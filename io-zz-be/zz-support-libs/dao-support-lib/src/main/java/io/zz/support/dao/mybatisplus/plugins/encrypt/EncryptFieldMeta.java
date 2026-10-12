package io.zz.support.dao.mybatisplus.plugins.encrypt;

import com.baomidou.mybatisplus.core.metadata.TableFieldInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.zz.support.common.exception.Zssert;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@link EncryptField} 元信息缓存：类 → 加密字段 / 加密属性名 / 加密列名。
 */
public final class EncryptFieldMeta {

    private static final Map<Class<?>, List<Field>> FIELD_CACHE = new ConcurrentHashMap<>(64);
    private static final Map<Class<?>, Set<String>> PROPERTY_CACHE = new ConcurrentHashMap<>(64);
    private static final Map<Class<?>, Set<String>> COLUMN_CACHE = new ConcurrentHashMap<>(64);

    private EncryptFieldMeta() {
    }

    /**
     * 类（含父类）上标注了 {@link EncryptField} 的字段
     */
    public static List<Field> encryptFields(Class<?> type) {
        return FIELD_CACHE.computeIfAbsent(type, EncryptFieldMeta::scanFields);
    }

    /**
     * 标注了 {@link EncryptField} 的属性名，用于匹配自定义 SQL 的具名参数（如 {@code #{email}}）
     */
    public static Set<String> encryptProperties(Class<?> entityClass) {
        return PROPERTY_CACHE.computeIfAbsent(entityClass, type -> {
            Set<String> properties = new HashSet<>(2);
            encryptFields(type).forEach(field -> properties.add(field.getName()));
            return Set.copyOf(properties);
        });
    }

    /**
     * 标注了 {@link EncryptField} 的数据库列名，用于匹配 Wrapper 生成的条件（如 {@code email = ?}）
     */
    public static Set<String> encryptColumns(Class<?> entityClass) {
        return COLUMN_CACHE.computeIfAbsent(entityClass, EncryptFieldMeta::scanColumns);
    }

    private static List<Field> scanFields(Class<?> type) {
        List<Field> fields = new ArrayList<>(2);
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (!field.isAnnotationPresent(EncryptField.class)) {
                    continue;
                }
                Zssert.isTrue(String.class.equals(field.getType()),
                        "@EncryptField 只能标注在 String 类型字段上: " + current.getName() + "." + field.getName());
                field.setAccessible(true);
                fields.add(field);
            }
        }
        return List.copyOf(fields);
    }

    private static Set<String> scanColumns(Class<?> entityClass) {
        TableInfo tableInfo = TableInfoHelper.getTableInfo(entityClass);
        if (tableInfo == null) {
            return Set.of();
        }
        Set<String> columns = new HashSet<>(2);
        for (TableFieldInfo fieldInfo : tableInfo.getFieldList()) {
            Field field = fieldInfo.getField();
            if (field != null && field.isAnnotationPresent(EncryptField.class)) {
                columns.add(fieldInfo.getColumn());
            }
        }
        return Set.copyOf(columns);
    }
}
