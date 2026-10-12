package io.zz.support.dao.support.wrapper;

import com.google.common.collect.ImmutableListMultimap;

/**
 * 封装底层的查询实现
 *
 */
public interface OperatorProcessor<T> {

    /**
     * 组装所有查询条件
     *
     * @param queryColumnMap
     * @param andOperator
     * @return
     */
    T assembleAllQueryWrapper(ImmutableListMultimap<String, CriteriaWrapper.QueryField> queryColumnMap, boolean andOperator);
}
