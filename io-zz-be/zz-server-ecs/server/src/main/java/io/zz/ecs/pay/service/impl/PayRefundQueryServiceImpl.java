package io.zz.ecs.pay.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.pay.dao.PayRefundMapper;
import io.zz.ecs.pay.entity.PayRefund;
import io.zz.ecs.pay.service.PayBeanConverter;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.ecs.pay.service.PayOrderQueryService.PayOrderDTO;
import io.zz.ecs.pay.service.PayRefundQueryService;
import io.zz.ecs.pay.service.PayRefundQueryService.ListReq;
import io.zz.ecs.pay.service.PayRefundQueryService.PageReq;
import io.zz.ecs.pay.service.PayRefundQueryService.PayRefundDTO;
import io.zz.ecs.pay.service.PayRefundQueryService.StatReq;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 支付退款单查询：只读，不发事件、不带操作人，与写操作（{@link PayRefundServiceImpl}）分开。
 */
@Service
@RequiredArgsConstructor
public class PayRefundQueryServiceImpl extends ServiceImpl<PayRefundMapper, PayRefund> implements PayRefundQueryService {

    private final PayBeanConverter beanConverter;
    /** 回填原支付单只走查询接口 */
    private final PayOrderQueryService payOrderQueryService;

    @Override
    public IPage<PayRefundDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<PayRefund> wrapper = req.toQueryWrapper();
        IPage<PayRefund> page = page(PageConverter.toMybatis(req, PayRefund.class), wrapper);

        IPage<PayRefundDTO> res = page.convert(beanConverter::fromPayRefund);
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<PayRefundDTO> list(ListReq req) {
        QueryWrapper<PayRefund> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<PayRefundDTO> list = list(wrapper).stream()
                .map(beanConverter::fromPayRefund)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(PayRefund.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联数据回填：一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<PayRefundDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !Boolean.TRUE.equals(req.getNeedPayOrder())) {
            return;
        }
        Set<Long> payOrderIds = records.stream()
                .map(PayRefund::getPayOrderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (payOrderIds.isEmpty()) {
            return;
        }
        Map<Long, PayOrderDTO> orderMap = payOrderQueryService
                // limit 显式给到 id 数量：默认 200 会在退款单较多时截断回填
                .list(PayOrderQueryService.ListReq.builder().ids(payOrderIds).limitSize(payOrderIds.size()).build())
                .stream()
                .collect(Collectors.toMap(PayOrderQueryService.PayOrderDTO::getId, e -> e, (a, b) -> a));
        records.forEach(e -> e.setPayOrder(orderMap.get(e.getPayOrderId())));
    }
}
