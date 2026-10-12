package io.zz.support.dao.support.wrapper;

import com.google.common.collect.*;
import io.zz.support.common.exception.ResultCode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collector;
import java.util.stream.Collectors;

/**
 * 将CriteriaWrapper转换为mysql的QueryWrapper
 */
@Slf4j
@Builder
@AllArgsConstructor
public class SimpleWrapperConverter<T> {

    private OperatorProcessor<T> operatorProcessor;
    /**
     * key = property value = column
     */
    private Map<String, String> fieldColumnMap;
    /**
     * key = property value = property class
     */
    private Map<String, Class<?>> fieldTypeMap;

    /**
     * value转换. key1 = value原来的type, key2 = targetType, value = 转换func
     */
    private static final Table<Class<?>, Class<?>, Function<Object, Object>> VALUE_CONVERTERS =
            ImmutableTable.<Class<?>, Class<?>, Function<Object, Object>>builder()
                    .put(Long.class, LocalDateTime.class, o -> Instant.ofEpochMilli((Long) o).atZone(ZoneId.systemDefault()).toLocalDateTime())
                    .put(Long.class, LocalDate.class, o -> Instant.ofEpochMilli((Long) o).atZone(ZoneId.systemDefault()).toLocalDate())
                    .put(Long.class, Date.class, o -> new Date((Long) o))
                    .build();


    public T toWrapper(CriteriaWrapper criteriaWrapper) {
        ListMultimap<String, CriteriaWrapper.QueryField> multimap = criteriaWrapper.getQueryFieldMap()
                .asMap().entrySet().stream()
                .collect(Multimaps.flatteningToMultimap(
                        query -> getColumnNotNull(query.getKey()),
                        query -> convertValue(query.getValue()).stream(),
                        ArrayListMultimap::create));
        return operatorProcessor.assembleAllQueryWrapper(ImmutableListMultimap.copyOf(multimap), criteriaWrapper.getAndOperator());
    }

    public T toWrapper(CriteriaWrapper criteriaWrapper, SimpleWrapperConverter... anotherConverters) {
        ListMultimap<String, CriteriaWrapper.QueryField> multimap = criteriaWrapper.getQueryFieldMap()
                .asMap().entrySet().stream()
                .collect(Multimaps.flatteningToMultimap(
                        query -> getColumnByConverters(query.getKey(), anotherConverters),
                        query -> convertValue(query.getValue()).stream(),
                        ArrayListMultimap::create));
        return operatorProcessor.assembleAllQueryWrapper(ImmutableListMultimap.copyOf(multimap), criteriaWrapper.getAndOperator());
    }

    public T toWrapper(List<CriteriaWrapper> criteriaWrappers) {
        ListMultimap<String, CriteriaWrapper.QueryField> multimap = criteriaWrappers.stream().
                flatMap(e -> e.getQueryFieldMap().asMap().entrySet().stream())
                .collect(Multimaps.flatteningToMultimap(
                        query -> getColumnByConverters(query.getKey()),
                        query -> convertValue(query.getValue()).stream(),
                        ArrayListMultimap::create));
        return operatorProcessor.assembleAllQueryWrapper(ImmutableListMultimap.copyOf(multimap), true);
    }

    public Optional<String> getColumn(String fieldName) {
        if (CriteriaWrapper.QueryField.isLogicalControlField(fieldName) ||
                CriteriaWrapper.QueryField.isJsonQueryField(fieldName)) {
            // 逻辑控制字段是虚拟字段，不需要查找；json查询字段是特殊语法，构造的字段不需要查找。
            return Optional.of(fieldName);
        }
        return Optional.ofNullable(fieldColumnMap.get(fieldName));
    }

    public String getColumnNotNull(String fieldName) {
        return getColumn(fieldName).orElseThrow(ResultCode.INVALID_PARAMS::toException);
    }

    public String getColumnByConverters(String fieldName, SimpleWrapperConverter... anotherConverters) {
        // 优先查找当前class的字段
        Optional<String> column = getColumn(fieldName);
        if (column.isPresent()) {
            return column.get();
        }
        for (SimpleWrapperConverter anotherConverter : anotherConverters) {
            column = anotherConverter.getColumn(fieldName);
            if (column.isPresent()) {
                return column.get();
            }
        }
        throw ResultCode.INVALID_PARAMS.toException();
    }

    /**
     * 转换QueryField的value
     *
     * @param queryFields
     * @return
     */
    private List<CriteriaWrapper.QueryField> convertValue(Collection<CriteriaWrapper.QueryField> queryFields) {
        return queryFields.stream()
                .map(queryField -> queryField.toBuilder().value(getConvertedValue(queryField)).build())
                .collect(Collectors.toList());
    }

    private Object getConvertedValue(CriteriaWrapper.QueryField queryField) {
        if (queryField.isLogicalControlField()) {
            List<CriteriaWrapper.QueryField> subfields = (List<CriteriaWrapper.QueryField>) queryField.getValue();
            // resolve 嵌套字段的字段和值
            for (final CriteriaWrapper.QueryField subfield : subfields) {
                subfield.setField(getColumnNotNull(subfield.getField()));
            }
        }

        if (queryField.getValue() == null) {
            return null;
        }

        //找到属性对应的类型与当前value的类型. 根据类型找到convert. 有则处理. 没有则直接返回
        Class<?> fieldType = fieldTypeMap.get(queryField.getField());
        Class<?> valueType = queryField.getValue().getClass();

        //如果sourceType
        if (Collection.class.isAssignableFrom(valueType)) {
            Collection collection = (Collection) queryField.getValue();
            return collection.stream()
                    .filter(Objects::nonNull)
                    .map(e -> {
                        Function<Object, Object> valueConverter = VALUE_CONVERTERS.get(e.getClass(), fieldType);
                        return valueConverter == null ? e : valueConverter.apply(e);
                    }).collect(getCollectionCollector(valueType));
        }

        Function<Object, Object> valueConverter = VALUE_CONVERTERS.get(valueType, fieldType);
        return valueConverter == null ? queryField.getValue() : valueConverter.apply(queryField.getValue());
    }

    private Collector getCollectionCollector(Class clazz) {
        if (List.class.isAssignableFrom(clazz)) {
            return Collectors.toList();
        }
        if (Set.class.isAssignableFrom(clazz)) {
            return Collectors.toSet();
        }
        throw new UnsupportedOperationException(String.format("unsupported collection type of %s", clazz.getSimpleName()));
    }
}