package io.zz.support.dao.support.wrapper;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum Operator {
    IN,
    LIKE,
    EQ,
    NE,
    GT,
    GE,
    LT,
    LE,
    IS_NULL,
    IS_NOT_NULL,
    BETWEEN,
    /**
     * start with
     */
    SW,
    /**
     * end with
     */
    EW,
    ORDER,
    OR,
    AND,
    NOT,
    /**
     * 添加
     * FULL_SEARCH
     */
    FS,
    /**
     * JSON解析，现只支持mysql json类型字段
     * 查询条件示例：{"name":"张三","time__GT":"1595235995326","carNo__LIKE":"川A"}
     */
    JSON,
    JSON_OR,
    /**
     * <pre>
     * JSON
     * 服务端 controller 接收参数示例代码:
     *
     * &#064;CriteriaField(field="bizData",  operator = Operator.JSON_QUERY)
     * private List<JSONQuery> bizData;
     *
     *
     * 调用端 查询参数构建 代码示例:
     * List<JSONQuery> bizData = List.of(
     *      JSONQuery.builder().jsonPath("$.city").data(List.of("chengdu","xian")).operator(Operator.IN).build(),
     *      JSONQuery.builder().jsonPath("$.name").data("street1").operator(Operator.EQ).build()
     * )
     * Param.builder().bizData(bizData).build();
     *
     * </pre>
     */
    JSON_QUERY,

    CONTAIN_ALL,
    NOT_IN,
    /**
     * 支持通过查询指定column, value传入map. 指定 distinct, sum等删除
     * eg: "id__SELECT": {"distinct": true, "function": "sum", "as": "count"}
     * 其他 select 只支持一个属性. 如果查询条件有多个. 只会保留最后一个
     */
    SELECT;

    public boolean allowNullValue() {
        return this == IS_NULL || this == IS_NOT_NULL;
    }
}