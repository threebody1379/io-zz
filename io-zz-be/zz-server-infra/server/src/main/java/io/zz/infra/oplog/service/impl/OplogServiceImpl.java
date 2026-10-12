package io.zz.infra.oplog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.oplog.dao.OplogMapper;
import io.zz.infra.oplog.entity.Oplog;
import io.zz.infra.oplog.service.OplogBeanConverter;
import io.zz.infra.oplog.service.OplogService;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 操作日志：上报写入 + 管理端查询。
 * <p>
 * saveBatch 不抛异常：日志上报失败不影响上游业务，仅记录 error 告警。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OplogServiceImpl extends ServiceImpl<OplogMapper, Oplog> implements OplogService {
    private final OplogBeanConverter oplogBeanConverter;

    @Override
    public IPage<OplogDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Oplog> wrapper = req.toQueryWrapper();
        IPage<Oplog> page = page(PageConverter.toMybatis(req, Oplog.class), wrapper);
        return page.convert(oplogBeanConverter::fromOplog);
    }

    @Override
    public List<OplogDTO> list(ListReq req) {
        QueryWrapper<Oplog> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(oplogBeanConverter::fromOplog)
                .collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Oplog.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }
}
