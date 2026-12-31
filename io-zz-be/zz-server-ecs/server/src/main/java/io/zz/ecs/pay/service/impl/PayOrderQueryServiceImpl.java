package io.zz.ecs.pay.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.pay.dao.PayOrderMapper;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.service.PayBeanConverter;
import io.zz.ecs.pay.service.PayChannelService;
import io.zz.ecs.pay.service.PayOrderQueryService;
import io.zz.ecs.pay.service.PayOrderQueryService.ListReq;
import io.zz.ecs.pay.service.PayOrderQueryService.PageReq;
import io.zz.ecs.pay.service.PayOrderQueryService.PayOrderDTO;
import io.zz.ecs.pay.service.PayOrderQueryService.StatReq;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 支付订单查询：只读，不发事件、不带操作人，与写操作（{@link PayOrderServiceImpl}）分开部署视角。
 */
@Service
@RequiredArgsConstructor
public class PayOrderQueryServiceImpl extends ServiceImpl<PayOrderMapper, PayOrder> implements PayOrderQueryService {

    private final PayBeanConverter beanConverter;
    private final PayChannelService payChannelService;

    @Override
    public IPage<PayOrderDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<PayOrder> wrapper = req.toQueryWrapper();
        IPage<PayOrder> page = page(PageConverter.toMybatis(req, PayOrder.class), wrapper);

        IPage<PayOrderDTO> res = page.convert(beanConverter::fromPayOrder);
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<PayOrderDTO> list(ListReq req) {
        QueryWrapper<PayOrder> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<PayOrderDTO> list = list(wrapper).stream()
                .map(beanConverter::fromPayOrder)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(PayOrder.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联数据回填：一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<PayOrderDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !Boolean.TRUE.equals(req.getNeedChannel())) {
            return;
        }
        Set<String> codes = records.stream()
                .map(PayOrder::getChannelCode)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());
        if (codes.isEmpty()) {
            return;
        }
        Map<String, PayChannelService.PayChannelDTO> channelMap = payChannelService
                .list(PayChannelService.ListReq.builder().codes(codes).build())
                .stream()
                .collect(Collectors.toMap(PayChannelService.PayChannelDTO::getCode, e -> e, (a, b) -> a));
        records.forEach(e -> {
            PayChannelService.PayChannelDTO channel = channelMap.get(e.getChannelCode());
            if (channel != null) {
                // 渠道参数含私钥 / signKey，订单列表只回显基础信息，禁止外泄
                channel.setConfig(null);
            }
            e.setChannel(channel);
        });
    }
}
