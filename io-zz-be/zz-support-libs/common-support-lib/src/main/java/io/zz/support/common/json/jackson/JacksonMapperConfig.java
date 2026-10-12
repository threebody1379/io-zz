package io.zz.support.common.json.jackson;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

public class JacksonMapperConfig {
    /**
     * 将统一配置应用到 JsonMapper.Builder（Spring 环境用）
     */
    public static void configure(JsonMapper.Builder builder) {
        builder
                // ===== 序列化 =====
                // 空对象输出{}不报错
                .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS)
                // Map 按键有序输出
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                // 自循环引用输出null，不抛异常（谨慎使用）
                .disable(SerializationFeature.FAIL_ON_SELF_REFERENCES)
                .enable(SerializationFeature.WRITE_SELF_REFERENCES_AS_NULL)
                // 空数组输出 []
                .enable(SerializationFeature.WRITE_EMPTY_JSON_ARRAYS)

                // ===== 反序列化 =====
                // 忽略前端多余未知字段（必配）
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                // 兼容单值自动转为数组，适配老旧接口
                .enable(DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY)
                // 金融高精度浮点使用BigDecimal
                .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                // 小数不能强制转整数，严格校验
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                // null绑定基本类型不报错，赋默认值
                .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                // 注意：不要开启 UNWRAP_ROOT_VALUE（根对象解包）。
                // 该配置会让所有反序列化强制要求 {"类名": {...}} 根包装，
                // 而本项目的序列化侧未开 WRAP_ROOT_VALUE（无根包装），
                // 会直接导致：Web 请求体解析、事件消息 Event/payload 解析全部报
                // "Root name does not match expected" 错误。
                // 注意：不要设置 propertyNamingStrategy(SNAKE_CASE)。
                // 本项目 Web 请求体/响应、demo.http、事件消息 Event/payload 全部为驼峰命名，
                // 设置 SNAKE_CASE 会让反序列化期望 s_value/operator_id 等字段名，
                // 导致所有驼峰字段匹配不上而注入 null。
                // 数据库列名与实体字段的 snake_case 转换由 MyBatis-Plus 独立处理，与 JSON 无关。
        //如果null 不输出则配置改行
        //.changeDefaultPropertyInclusion(incl -> incl.withValueInclusion(JsonInclude.Include.NON_NULL))
        ;
    }

    public static void prettyConfigure(JsonMapper.Builder builder) {
        configure(builder);
        //换行输出
        builder.enable(SerializationFeature.INDENT_OUTPUT);
    }

    /**
     * 创建 JsonMapper 实例（非 Spring 环境用）
     */
    public static JsonMapper create() {
        JsonMapper.Builder builder = JsonMapper.builder();
        configure(builder);
        return builder.build();
    }

    /**
     * 创建 JsonMapper 实例（非 Spring 环境用）
     */
    public static JsonMapper createPretty() {
        JsonMapper.Builder builder = JsonMapper.builder();
        prettyConfigure(builder);
        return builder.build();
    }
}
