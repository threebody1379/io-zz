package io.zz.support.dao.support.mysql;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.core.metadata.TableFieldInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.google.common.base.Strings;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.wrapper.SimpleWrapperConverter;
import org.apache.commons.lang3.StringUtils;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class MybatisPlusConverterUtils {

    private static Map<Class, SimpleWrapperConverter<QueryWrapper>> converters = new ConcurrentHashMap<>(32);

    public static SimpleWrapperConverter<QueryWrapper> getWrapperConverter(Class entityClass) {
        return converters.computeIfAbsent(entityClass, clazz ->
                SimpleWrapperConverter.<QueryWrapper>builder()
                        .operatorProcessor(new MybatisPlusOperatorProcessor())
                        .fieldColumnMap(getFieldMapping(clazz))
                        .fieldTypeMap(getFieldTypeMapping(clazz))
                        .build());
    }

    /**
     * 返回class中property 对应的 column
     *
     * @param clazz
     * @return
     */
    public static Map<String, String> getFieldMapping(Class clazz) {
        // XXX: TableInfoHelper.getTableInfo(clazz).getFieldList返回的映射关系是不包含@TableId注解（会导致根据id查询的列找不到。）
        //  在获取property和column映射关系的时候，需要聚合filedList和@TableId
        TableInfo tableInfo = TableInfoHelper.getTableInfo(clazz);
        Map<String, String> fieldMap = tableInfo.getFieldList().stream()
                .collect(Collectors.toMap(TableFieldInfo::getProperty, TableFieldInfo::getColumn));
        if (!Strings.isNullOrEmpty(tableInfo.getKeyProperty())) {
            fieldMap.put(tableInfo.getKeyProperty(), tableInfo.getKeyColumn());
        }
        return fieldMap;
    }

    /**
     * 返回class中property 对应的 propertyClass
     *
     * @param clazz
     * @return
     */
    public static Map<String, Class<?>> getFieldTypeMapping(Class clazz) {
        TableInfo tableInfo = TableInfoHelper.getTableInfo(clazz);
        Map<String, Class<?>> fieldTypeMap = tableInfo.getFieldList().stream()
                .collect(Collectors.toMap(TableFieldInfo::getProperty, TableFieldInfo::getPropertyType));

        if (!Strings.isNullOrEmpty(tableInfo.getKeyProperty())) {
            fieldTypeMap.put(tableInfo.getKeyProperty(), tableInfo.getKeyType());
        }
        return fieldTypeMap;
    }

    /**
     * 将 id__ASC 格式转换为 orderItems, 用于排序
     *
     * @param sorts     id__ASC, createTime__DESC
     * @param entityClz
     * @return orderItems[column, sort]
     */
    public static List<OrderItem> convertOrderItems(List<String> sorts, Class entityClz) {
        if (CollectionUtils.isEmpty(sorts)) {
            return ImmutableList.of();
        }
        Map<String, String> fieldColumnMap = entityClz == null ? ImmutableMap.of() : MybatisPlusConverterUtils.getFieldMapping(entityClz);

        List<OrderItem> orderItems = sorts.stream()
                .map(e -> {
                    String property = StringUtils.substringBefore(e, IPageReq.SORT_DELIMITER);
                    // 尝试把实体类上的字段转换为数据库column
                    if (fieldColumnMap.containsKey(property)) {
                        property = fieldColumnMap.get(property);
                    }
                    String direction = StringUtils.substringAfter(e, IPageReq.SORT_DELIMITER);
                    if (direction != null && IPageReq.SORT_DESC.equals(direction)) {
                        return OrderItem.desc(property);
                    }
                    return OrderItem.asc(property);
                })
                .collect(Collectors.toList());

        return orderItems;
    }
}
