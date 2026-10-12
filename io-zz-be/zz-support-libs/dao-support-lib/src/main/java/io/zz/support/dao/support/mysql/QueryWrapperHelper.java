package io.zz.support.dao.support.mysql;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.google.common.collect.Lists;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.dao.support.wrapper.CriteriaWrapper;
import io.zz.support.dao.support.wrapper.SimpleWrapperConverter;
import org.springframework.util.CollectionUtils;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public class QueryWrapperHelper {

    public static <T> QueryWrapper<T> fromBean(Object bean, Class<T> clazz) {
        SimpleWrapperConverter<QueryWrapper> converter = MybatisPlusConverterUtils.getWrapperConverter(clazz);
        return converter.toWrapper(CriteriaWrapper.fromBean(bean));
    }

    public static <T> QueryWrapper<T> fromMap(Map<String, Object> map, Class<T> clazz) {
        SimpleWrapperConverter<QueryWrapper> converter = MybatisPlusConverterUtils.getWrapperConverter(clazz);
        return converter.toWrapper(CriteriaWrapper.builder().queryField(map).build());
    }

    public static <T> QueryWrapper<T> from(Object bean, Map<String, Object> map, Class<T> clazz) {
        SimpleWrapperConverter<QueryWrapper> converter = MybatisPlusConverterUtils.getWrapperConverter(clazz);
        Zssert.check(bean != null || !CollectionUtils.isEmpty(map), ResultCode.INVALID_PARAMS, "查询条件bean/map不能都为空");
        List<CriteriaWrapper> wrappers = Lists.newArrayList();
        if (bean != null) {
            wrappers.add(CriteriaWrapper.fromBean(bean));
        }
        if (!CollectionUtils.isEmpty(map)) {
            wrappers.add(CriteriaWrapper.builder().queryField(map).build());
        }
        return converter.toWrapper(wrappers);
    }

    public static <T> QueryWrapper<T> fromBean(Object bean, Class<T> clazz,
                                               Function<CriteriaWrapper.QueryField, List<CriteriaWrapper.QueryField>> fieldConverter) {
        SimpleWrapperConverter<QueryWrapper> converter = MybatisPlusConverterUtils.getWrapperConverter(clazz);
        return converter.toWrapper(CriteriaWrapper.fromBean(bean, true, fieldConverter));
    }

    public static <T> QueryWrapper<T> fromBean(Object bean, Class<T> clazz, Class... others) {
        SimpleWrapperConverter<QueryWrapper> converter = MybatisPlusConverterUtils.getWrapperConverter(clazz);
        return converter.toWrapper(CriteriaWrapper.fromBean(bean), Arrays.stream(others)
                .map(MybatisPlusConverterUtils::getWrapperConverter).toArray(SimpleWrapperConverter[]::new));
    }

    public static <T> QueryWrapper<T> fromMap(Map<String, Object> map, Class<T> clazz, Class... others) {
        SimpleWrapperConverter<QueryWrapper> converter = MybatisPlusConverterUtils.getWrapperConverter(clazz);
        return converter.toWrapper(CriteriaWrapper.builder().queryField(map).build(), Arrays.stream(others)
                .map(MybatisPlusConverterUtils::getWrapperConverter).toArray(SimpleWrapperConverter[]::new));
    }

    public static <T> QueryWrapper<T> fromBean(Object bean, Class<T> clazz,
                                               Function<CriteriaWrapper.QueryField,
                                                       List<CriteriaWrapper.QueryField>> fieldConverter,
                                               Class... others) {
        SimpleWrapperConverter<QueryWrapper> converter = MybatisPlusConverterUtils.getWrapperConverter(clazz);
        return converter.toWrapper(CriteriaWrapper.fromBean(bean, true, fieldConverter), Arrays.stream(others)
                .map(MybatisPlusConverterUtils::getWrapperConverter).toArray(SimpleWrapperConverter[]::new));
    }
}
