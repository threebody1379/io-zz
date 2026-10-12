package io.zz.support.common.web.req;

import com.google.common.collect.ImmutableList;
import io.zz.support.common.enums.OrderEnum;

import java.util.List;

public interface IPageReq {
    Integer DEFAULT_PAGE_NUMBER = 1;
    Integer DEFAULT_PAGE_SIZE = 20;
    Integer MAX_PAGE_SIZE = 30000;

    String SORT_DELIMITER = "__";
    String SORT_DESC = OrderEnum.DESC.name();
    String SORT_ASC = OrderEnum.ASC.name();

    default Integer getPage() {
        return DEFAULT_PAGE_NUMBER;
    }

    default Integer getPageSize() {
        return DEFAULT_PAGE_SIZE;
    }

    default List<String> getSort() {
        return ImmutableList.of();
    }

    /**
     * 部分分页不需要查询count，支持指定是否查询count
     *
     * @return
     */
    default Boolean isSearchCount() {
        return true;
    }
}
