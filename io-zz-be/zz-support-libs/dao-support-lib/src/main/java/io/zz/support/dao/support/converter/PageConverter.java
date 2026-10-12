package io.zz.support.dao.support.converter;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.common.web.resp.PageResp;
import io.zz.support.dao.support.mysql.MybatisPlusConverterUtils;
import lombok.experimental.UtilityClass;
import org.apache.commons.lang3.BooleanUtils;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static java.util.stream.Collectors.toList;

@UtilityClass
public class PageConverter {

    /**
     * 将bfs page转换为MybatisPlus的IPage
     * 支持根据entity上的字段来排序
     *
     * @param page
     * @param entityClz
     * @param <R>
     * @return
     */
    public static <R> IPage<R> toMybatis(IPageReq page, Class<R> entityClz) {
        int pageSize = Math.min(Optional.ofNullable(page.getPageSize()).orElse(IPageReq.DEFAULT_PAGE_SIZE), IPageReq.MAX_PAGE_SIZE);
        Integer current = Optional.ofNullable(page.getPage()).orElse(IPageReq.DEFAULT_PAGE_NUMBER);

        com.baomidou.mybatisplus.extension.plugins.pagination.Page<R> myBatisPage
                = new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(current, pageSize);
        List<OrderItem> orderItems = MybatisPlusConverterUtils.convertOrderItems(page.getSort(), entityClz);
        myBatisPage.setOrders(orderItems);
        myBatisPage.setSearchCount(BooleanUtils.isNotFalse(page.isSearchCount()));

        return myBatisPage;
    }

    /**
     * 将MybatisPlus的IPage转换为spring的Page, 用于返回
     *
     * @param page
     * @param <T>
     * @return
     */
    public static <T> PageResp toResp(IPage<T> page) {
        List<String> sorts = page.orders().stream()
                .map(e -> e.getColumn().concat(IPageReq.SORT_DELIMITER).concat(e.isAsc() ? IPageReq.SORT_ASC : IPageReq.SORT_DESC))
                .collect(toList());
        PageResp result = PageResp.builder()
                .total(page.getTotal())
                .current(page.getCurrent())
                .size(page.getSize())
                .build();

        result.setTotal(page.getTotal());
        result.setData(page.getRecords());

        return result;
    }

    /**
     * 读取 bfs 的 page 请求，读取 mybatis 并将结果转换成 bfs 的 page
     * mybatisPage(page, p->xxxDao.selectPage(p, query));
     * XXX 针对排序字段作出优化，通过传入entityClz用于确定排序sql中的真实字段名
     */
    public static <T, R> PageResp<R> toResp(IPageReq page, Function<IPage, IPage> pageLoader, Class<T> entityClz) {
        final IPage<T> p = PageConverter.toMybatis(page, entityClz);
        IPage<T> iPage = pageLoader.apply(p);
        return PageConverter.toResp(iPage);
    }

    public static <T, R> PageResp<R> toResp(IPage<T> page, Function<? super T, ? extends R> mapper) {
        List<R> collect = page.getRecords().stream().map(mapper).collect(toList());

        PageResp result = PageResp.builder()
                .total(page.getTotal())
                .current(page.getCurrent())
                .size(page.getSize())
                .build();
        result.setData(collect);
        return result;
    }
}
