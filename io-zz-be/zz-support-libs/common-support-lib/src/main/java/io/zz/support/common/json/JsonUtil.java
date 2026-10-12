package io.zz.support.common.json;

import io.zz.support.common.json.jackson.JacksonMapperConfig;
import lombok.experimental.UtilityClass;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

@UtilityClass
public class JsonUtil {
    // 单例：基础包全局唯一的 JsonMapper
    private static final JsonMapper MAPPER = JacksonMapperConfig.create();
    private static final JsonMapper PRETTY_MAPPER = JacksonMapperConfig.create();

    /**
     * 获取 JsonMapper 实例（供高级用法）
     */
    public static JsonMapper mapper() {
        return MAPPER;
    }

    // ===== 序列化 =====
    public static String toJsonString(Object obj) {
        return MAPPER.writeValueAsString(obj);
    }

    public static String toPrettyJsonString(Object obj) {
        return PRETTY_MAPPER.writeValueAsString(obj);
    }

    public static byte[] toBytes(Object obj) {
        return MAPPER.writeValueAsBytes(obj);
    }

    public static JsonNode toTree(Object obj) {
        return MAPPER.valueToTree(obj);
    }

    // ===== 反序列化 =====
    public static <T> T toObject(String json, Class<T> clazz) {
        return MAPPER.readValue(json, clazz);
    }

    public static <T> T toObject(String json, TypeReference<T> typeRef) {
        return MAPPER.readValue(json, typeRef);
    }

    public static <T> T toObject(byte[] bytes, Class<T> clazz) {
        return MAPPER.readValue(bytes, clazz);
    }
    public static <T> T toObject(Map<String, Object> values, Class<T> clazz) {
        return MAPPER.readValue(toJsonString(values), clazz);
    }

    public static <T> List<T> toObjectList(String json, Class<T> elementClass) {
        return MAPPER.readValue(json, new TypeReference<>() {
        });
    }

    public static Map<String, Object> toMap(String json) {
        return MAPPER.readValue(json, new TypeReference<>() {
        });
    }

    // ===== 树模型 =====
    public static JsonNode readTree(String json) {
        return MAPPER.readTree(json);
    }

    public static JsonNode readTree(byte[] json) {
        if (json == null || json.length == 0 || json[0] != '{') {
            return null;
        }
        try {
            return JsonUtil.mapper().readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    // ===== 转换 =====
    public static <T> T convert(Object from, Class<T> toType) {
        return MAPPER.convertValue(from, toType);
    }
}
