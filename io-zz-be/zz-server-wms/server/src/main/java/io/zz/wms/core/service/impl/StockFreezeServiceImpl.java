package io.zz.wms.core.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.wms.core.dao.StockFreezeMapper;
import io.zz.wms.core.domain.StockFreeze;
import io.zz.wms.core.service.BeanConverter;
import io.zz.wms.core.service.StockFreezeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockFreezeServiceImpl extends ServiceImpl<StockFreezeMapper, StockFreeze> implements StockFreezeService {

    private final BeanConverter beanConverter;

    @Override
    public IPage<StockFreezeDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        return page(PageConverter.toMybatis(req, StockFreeze.class), req.toQueryWrapper())
                .convert(beanConverter::fromStockFreeze);
    }

    @Override
    public List<StockFreezeDTO> list(ListReq req) {
        QueryWrapper<StockFreeze> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        return list(wrapper).stream().map(beanConverter::fromStockFreeze).toList();
    }
}
