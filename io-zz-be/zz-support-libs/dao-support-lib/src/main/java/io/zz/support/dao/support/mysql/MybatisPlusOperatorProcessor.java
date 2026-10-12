package io.zz.support.dao.support.mysql;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.google.common.base.Strings;
import com.google.common.collect.ImmutableListMultimap;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.dao.support.wrapper.CriteriaWrapper;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.support.dao.support.wrapper.OperatorProcessor;
import io.zz.support.dao.support.wrapper.TriConsumer;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.data.domain.Sort;
import org.springframework.util.CollectionUtils;
import tools.jackson.databind.JsonNode;

import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

public class MybatisPlusOperatorProcessor<T> implements OperatorProcessor<QueryWrapper<T>> {
    private final static Pattern COLUMN_PATTERN = Pattern.compile("^\\w+$");

    @Override
    public QueryWrapper<T> assembleAllQueryWrapper(ImmutableListMultimap<String, CriteriaWrapper.QueryField> queryColumnMap, boolean andOperator) {
        QueryWrapper<T> queryWrapper = Wrappers.query();
        queryColumnMap.asMap().forEach((column, queryFields) -> {
            // 获取processor，拼装wrapper
            if (andOperator) {
                queryFields.forEach(queryField -> get(queryField.getOperator())
                        .accept(queryWrapper, queryField.getColumnWithPrefix(column), queryField.getValue()));
            } else {
                queryFields.forEach(queryField -> {
                    get(queryField.getOperator())
                            .accept(queryWrapper, queryField.getColumnWithPrefix(column), queryField.getValue());
                    queryWrapper.or();
                });
            }
        });
        return queryWrapper;
    }

    public TriConsumer<QueryWrapper<T>, String, Object> get(Operator operator) {
        switch (operator) {
            case LIKE:
                return QueryWrapper::like;
            case EQ:
                return QueryWrapper::eq;
            case LT:
                return QueryWrapper::lt;
            case LE:
                return QueryWrapper::le;
            case GT:
                return QueryWrapper::gt;
            case GE:
                return QueryWrapper::ge;
            case NE:
                return QueryWrapper::ne;
            case SW:
                return QueryWrapper::likeRight;
            case EW:
                return QueryWrapper::likeLeft;
            case IN:
                return this::in;
            case IS_NULL:
                return this::isNull;
            case IS_NOT_NULL:
                return this::isNotNull;
            case BETWEEN:
                return this::between;
            case ORDER:
                return this::order;
            case OR:
                return this::or;
            case JSON:
                return this::json;
            case JSON_OR:
                return this::jsonOr;
            case JSON_QUERY:
                return this::jsonQuery;
            case NOT_IN:
                return this::notIn;
            case SELECT:
                return this::select;
            case FS:
            case CONTAIN_ALL:
            case NOT:
                throw new UnsupportedOperationException("暂不支持的操作符");

            default:
                throw ResultCode.INVALID_PARAMS.toException();
        }
    }

    private void jsonQuery(QueryWrapper<T> tQueryWrapper, String column, Object value) {
        List<JSONQuery> valueList = (List) value;
        if (CollectionUtils.isEmpty(valueList)) {
            return;
        }

        valueList.forEach(v -> v.assembleQueryWrapper(tQueryWrapper, this, column));
    }

    private void or(QueryWrapper<T> queryWrapper, String column, Object value) {
        List<CriteriaWrapper.QueryField> criterials = (List<CriteriaWrapper.QueryField>) value;
        queryWrapper.and(e -> {
            for (CriteriaWrapper.QueryField q : criterials) {
                get(q.getOperator()).accept(e, q.getFieldWithPrefix(), q.getValue());
                e.or();
            }
        });
    }

    private void json(QueryWrapper<T> queryWrapper, String column, Object value) {
        List<CriteriaWrapper.QueryField> criterials = (List<CriteriaWrapper.QueryField>) value;
        queryWrapper.and(e -> {
            for (CriteriaWrapper.QueryField q : criterials) {
                get(q.getOperator()).accept(e, q.getFieldWithPrefix(), q.getValue());
            }
        });
    }

    private void jsonOr(QueryWrapper<T> queryWrapper, String column, Object value) {
        List<CriteriaWrapper.QueryField> criterials = (List<CriteriaWrapper.QueryField>) value;
        queryWrapper.and(e -> {
            for (CriteriaWrapper.QueryField q : criterials) {
                get(q.getOperator()).accept(e, q.getFieldWithPrefix(), q.getValue());
                e.or();
            }
        });
    }

    private void isNull(QueryWrapper<T> queryWrapper, String column, Object value) {
        queryWrapper.isNull(column);
    }

    private void isNotNull(QueryWrapper<T> queryWrapper, String column, Object value) {
        queryWrapper.isNotNull(column);
    }

    private void between(QueryWrapper queryWrapper, String column, Object value) {
        List valueList = (List) value;
        queryWrapper.between(column, valueList.get(0), valueList.get(1));
    }

    private void in(QueryWrapper<T> queryWrapper, String column, Object v) {
        Collection values = (Collection) v;
        boolean isJson = CriteriaWrapper.QueryField.isJsonQueryField(column);
        if (isJson) {
            queryWrapper.and(w -> values.forEach(value -> w.or().apply(column + "={0}", value)));
        } else {
            queryWrapper.in(column, values);
        }
    }

    private void notIn(QueryWrapper<T> queryWrapper, String column, Object v) {
        Collection values = (Collection) v;
        boolean isJson = CriteriaWrapper.QueryField.isJsonQueryField(column);
        if (isJson) {
            queryWrapper.and(w -> values.forEach(value -> w.apply(column + "!={0}", value)));
        } else {
            queryWrapper.notIn(column, values);
        }
    }

    private void order(QueryWrapper<T> queryWrapper, String column, Object value) {
        // 如果value不能转成Direction，会抛异常
        if (Sort.Direction.fromString(String.valueOf(value)).isDescending()) {
            queryWrapper.orderByDesc(column);
            return;
        }

        queryWrapper.orderByAsc(column);
    }

    /**
     * 支持通过查询指定column, value传入map. 指定 distinct, sum等删除
     * eg: "id__SELECT": {"distinct": true, "function": "sum"}
     * 其他 select 只支持一个属性. 如果查询条件有多个. 只会保留最后一个
     */
    private void select(QueryWrapper<T> queryWrapper, String column, Object v) {
        JsonNode jsonNode = JsonUtil.readTree(JsonUtil.toJsonString(v));

        Boolean isDistinct = BooleanUtils.isTrue(jsonNode.path("distinct").asBoolean());
        String selectColumn = String.format("%s%s", isDistinct ? "distinct " : StringUtils.EMPTY, column);
        String function = jsonNode.path("function").asString();
        if (!Strings.isNullOrEmpty(function)) {
            selectColumn = String.format("%s(%s)", function, selectColumn);
        }

        //优先使用别名alias, 再使用as 以及当前的colum作为返回. 不推荐使用as
        String asColumn = StringUtils.firstNonBlank(jsonNode.path("alias").asString(),
                jsonNode.path("as").asString(),
                column);
        //校验只能是字母,数字,下划线. 避免sql注入
        boolean isValidColumn = COLUMN_PATTERN.matcher(asColumn).matches();
        Zssert.check(isValidColumn, ResultCode.INVALID_PARAMS, "别名{}不正确", asColumn);

        queryWrapper.select(String.format("%s as `%s`", selectColumn, asColumn));
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class JSONQuery {
        private String jsonPath;
        private Object data;
        @Builder.Default
        private Operator operator = Operator.EQ;

        public <T> void assembleQueryWrapper(QueryWrapper<T> queryWrapper, MybatisPlusOperatorProcessor<T> processor, String column) {
            // 特殊处理Boolean的EQ & NE查询。
            // 调试发现，json查询中，对Boolean类型的参数，在放到参数列表的时候没有问题，但查询结果不对。通过进一步调试发现，true/false在最终的查询语句中体现出来是 数字1/0
            // 问题的原因在于，jdbc驱动程序(mysql-connector-java)，在PreparedStatement中，设置参数的时候 setBoolean会将 boolean 写为true=1或者false=0（有参数可配置，此为默认行为）
            // 参考：com.mysql.jdbc.PreparedStatement#setBoolean，/com/mysql/jdbc/PreparedStatement.java:2931
            if ((operator == Operator.EQ || operator == Operator.NE) && data instanceof Boolean) {
                String op = operator == Operator.EQ ? " = " : " <> ";
                queryWrapper.apply(MysqlJsonHelper.buildJsonField(column, jsonPath) + op + data);
                return;
            }

            if (operator != Operator.OR) {
                // json in. 5.7 mysql 不支持in操作，但是本类的 in() 和 notIn() 方法已经对此做了处理，可以直接使用
                processor.get(operator)
                        .accept(queryWrapper, MysqlJsonHelper.buildJsonField(column, jsonPath), data);
                return;
            }
            // OR ，特殊处理
            List<JSONQuery> jsonQueries;
            try {
                jsonQueries = JsonUtil.toObjectList(JsonUtil.toJsonString(data), JSONQuery.class);
                Zssert.checkNotEmpty(jsonQueries, "jsonQuery参数格式错误");
            } catch (Exception e) {
                throw ResultCode.INVALID_PARAMS.toException("jsonQuery参数格式错误");
            }
            queryWrapper.and(wrapper -> jsonQueries.forEach(jsonQuery ->
                    wrapper.or(queryWrapper1 -> jsonQuery.assembleQueryWrapper(queryWrapper1, processor, column))));
        }
    }

}
