package io.zz.support.dao.support.mysql;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.TableFieldInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.google.common.base.Preconditions;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Lists;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.exception.ResultCode;
import org.apache.commons.lang3.StringUtils;
import org.springframework.cglib.beans.BeanMap;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 */
public class MybatisPlusHelper {

    private static final Integer LIMIT = 1_000;

    public static <T> List<T> drainAll(BaseMapper<T> baseMapper, QueryWrapper<T> queryWrapper,
                                       SFunction<T, Long> idFunction) {
        return drainAll(baseMapper, queryWrapper::lambda, idFunction, LIMIT);
    }

    public static <T> List<T> drainAll(BaseMapper<T> baseMapper, QueryWrapper<T> queryWrapper,
                                       SFunction<T, Long> idFunction, int limit) {
        return drainAll(baseMapper, queryWrapper::lambda, idFunction, limit);
    }

    public static <T> List<T> drainAll(BaseMapper<T> baseMapper, Supplier<LambdaQueryWrapper<T>> wrapperSupplier,
                                       SFunction<T, Long> idFunction) {
        return drainAll(baseMapper, wrapperSupplier, idFunction, LIMIT);
    }

    public static <T> List<T> drainAll(BaseMapper<T> baseMapper, Supplier<LambdaQueryWrapper<T>> wrapperSupplier,
                                       SFunction<T, Long> idFunction, int limit) {
        LambdaQueryWrapper<T> queryWrapper = wrapperSupplier.get();
        Preconditions.checkArgument(!StringUtils.containsIgnoreCase(queryWrapper.getSqlSegment(), "order by"),
                "queryWrapper不能含有order by");

        LambdaQueryWrapper<T> nextQueryWrapper = wrapperSupplier.get();
        Preconditions.checkArgument(queryWrapper != nextQueryWrapper,
                "wrapperSupplier需要返回不同的LambdaQueryWrapper实例");

        Function<Long, Wrapper<T>> wrapperFunc = startId -> wrapperSupplier.get()
                .gt(idFunction, startId)
                .orderByAsc(idFunction)
                .last(" limit " + limit);
        return drainAll(baseMapper, wrapperFunc, idFunction::apply, limit);
    }

    private static <T> List<T> drainAll(BaseMapper<T> baseMapper, Function<Long, Wrapper<T>> wrapperFunc,
                                        Function<T, Long> startIdFunc, int limit) {
        List<T> totalData = Lists.newArrayList();
        Long startId = 0L;
        while (true) {
            List<T> records = baseMapper.selectList(wrapperFunc.apply(startId));
            totalData.addAll(records);

            if (records.size() < limit) {
                break;
            }

            T lastOne = records.get(records.size() - 1);
            startId = startIdFunc.apply(lastOne);
        }
        return totalData;
    }

    public static <T> int pageRunAll(BaseMapper<T> baseMapper, QueryWrapper<T> queryWrapper,
                                     SFunction<T, Long> idFunction, Consumer<List<T>> consumer) {
        return pageRunAll(baseMapper, queryWrapper::lambda, idFunction, LIMIT, consumer);
    }

    public static <T> int pageRunAll(BaseMapper<T> baseMapper, QueryWrapper<T> queryWrapper,
                                     SFunction<T, Long> idFunction, int limit, Consumer<List<T>> consumer) {
        return pageRunAll(baseMapper, queryWrapper::lambda, idFunction, limit, consumer);
    }

    public static <T> int pageRunAll(BaseMapper<T> baseMapper, Supplier<LambdaQueryWrapper<T>> wrapperSupplier,
                                     SFunction<T, Long> idFunction, Consumer<List<T>> consumer) {
        return pageRunAll(baseMapper, wrapperSupplier, idFunction, LIMIT, consumer);
    }

    /**
     * 提供分页处理能力
     *
     * @param consumer 对每一次page查询，进行批处理的consumer
     * @return 总共处理数量
     */
    public static <T> int pageRunAll(BaseMapper<T> baseMapper, Supplier<LambdaQueryWrapper<T>> wrapperSupplier,
                                     SFunction<T, Long> idFunction, int limit, Consumer<List<T>> consumer) {
        LambdaQueryWrapper<T> queryWrapper = wrapperSupplier.get();
        Preconditions.checkArgument(!StringUtils.containsIgnoreCase(queryWrapper.getSqlSegment(), "order by"),
                "queryWrapper不能含有order by");

        LambdaQueryWrapper<T> nextQueryWrapper = wrapperSupplier.get();
        Preconditions.checkArgument(queryWrapper != nextQueryWrapper,
                "wrapperSupplier需要返回不同的LambdaQueryWrapper实例");

        Function<Long, Wrapper<T>> wrapperFunc = startId -> wrapperSupplier.get()
                .gt(idFunction, startId)
                .orderByAsc(idFunction)
                .last(" limit " + limit);
        return pageRunAll(baseMapper, wrapperFunc, idFunction::apply, limit, consumer);
    }

    /**
     * 判断 entity 属性是否为null. ignoreFields指定不检查字段, 如id. modifier等
     */
    public static boolean nonNullContent(Object entity, String... ignoreFields) {
        Zssert.checkNonNull(entity, ResultCode.INVALID_PARAMS, "entity不能为Null");
        Set<String> allFields = TableInfoHelper.getTableInfo(entity.getClass()).getFieldList().stream()
                .map(TableFieldInfo::getProperty).collect(Collectors.toSet());
        Zssert.check(!allFields.isEmpty(), ResultCode.INVALID_PARAMS, "非Mybatis对象");
        Set<String> ignoreCheckFields = Optional.ofNullable(ignoreFields)
                .map(e -> Arrays.stream(e).collect(Collectors.toSet())).orElse(ImmutableSet.of());

        BeanMap beanMap = BeanMap.create(entity);
        boolean changed = beanMap.keySet().stream()
                .filter(e -> allFields.contains(e) && !ignoreCheckFields.contains(e))
                .anyMatch(e -> beanMap.get(e) != null);
        return changed;
    }

    private static <T> int pageRunAll(BaseMapper<T> baseMapper, Function<Long, Wrapper<T>> wrapperFunc,
                                      Function<T, Long> startIdFunc, int limit, Consumer<List<T>> consumer) {
        Long startId = 0L;
        int total = 0;
        while (true) {
            List<T> records = baseMapper.selectList(wrapperFunc.apply(startId));
            if (records.isEmpty()) {
                return total;
            }
            consumer.accept(records);
            total = total + records.size();

            if (records.size() < limit) {
                break;
            }

            T lastOne = records.get(records.size() - 1);
            startId = startIdFunc.apply(lastOne);
        }

        return total;
    }
}
