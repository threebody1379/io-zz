package io.zz.support.common.utils;

import lombok.experimental.UtilityClass;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 配置类字段元数据：供 {@code web-options} 返回给前端，按配置类型动态渲染表单。
 * <p>
 * 每项含 {@code name} / {@code type}（类型简名），字段为枚举时额外含 {@code values}（枚举名列表）；
 * 沿父类链收集继承字段，跳过静态字段与编译器合成字段。
 */
@UtilityClass
public class ConfigFieldUtils {

    /**
     * @param configClass 配置类；为 null 时返回空列表
     * @return 有序的字段元数据列表
     */
    public List<Map<String, Object>> getConfigFields(Class<?> configClass) {
        List<Map<String, Object>> fields = new ArrayList<>();
        for (Class<?> clazz = configClass; clazz != null && clazz != Object.class; clazz = clazz.getSuperclass()) {
            for (Field field : clazz.getDeclaredFields()) {
                if (field.isSynthetic() || Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("name", field.getName());
                meta.put("type", field.getType().getSimpleName());
                if (field.getType().isEnum()) {
                    meta.put("values", Arrays.stream(field.getType().getEnumConstants())
                            .map(Object::toString).toList());
                }
                fields.add(meta);
            }
        }
        return fields;
    }
}
