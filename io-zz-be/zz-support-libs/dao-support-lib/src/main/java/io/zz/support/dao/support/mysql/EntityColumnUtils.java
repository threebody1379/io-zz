package io.zz.support.dao.support.mysql;

import io.zz.support.common.exception.Zssert;
import lombok.experimental.UtilityClass;

/**
 * 实体属性名 → 列名：基于 MyBatis-Plus 的 property→column 白名单转换，
 * 非法属性名抛 {@code INVALID_PARAMS}，避免把外部传入的属性名直接拼进 SQL。
 * <p>
 * 供 upsert 显式置空（{@code updateNullFields}）、IS NULL 条件等场景统一使用，实体本身不再重复定义 {@code columnOf}。
 */
@UtilityClass
public class EntityColumnUtils {

    public String columnOf(Class<?> entityClass, String property) {
        String column = MybatisPlusConverterUtils.getFieldMapping(entityClass).get(property);
        Zssert.checkNonNull(column, "不支持置空的字段[" + property + "]");
        return column;
    }
}
