package io.zz.infra.seqno.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.seqno.dao.SeqnoLogMapper;
import io.zz.infra.seqno.entity.SeqnoLog;
import io.zz.infra.seqno.service.BeanConverter;
import io.zz.infra.seqno.service.SeqnoLogService;
import io.zz.support.dao.support.converter.PageConverter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SeqnoLogServiceImpl extends ServiceImpl<SeqnoLogMapper, SeqnoLog> implements SeqnoLogService {

    private final BeanConverter beanConverter;

    @Override
    public IPage<SeqnoLogDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<SeqnoLog> wrapper = req.toQueryWrapper();
        IPage<SeqnoLog> page = page(PageConverter.toMybatis(req, SeqnoLog.class), wrapper);
        return page.convert(beanConverter::fromLog);
    }

    @Override
    public List<SeqnoLogDTO> list(ListReq req) {
        QueryWrapper<SeqnoLog> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromLog)
                .collect(Collectors.toList());
    }
}
