package io.zz.wms.core.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.StockRecordMapper;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.event.inner.CoreEventCode;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.core.service.BeanConverter;
import io.zz.wms.core.service.StockRecordService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockRecordServiceImpl extends ServiceImpl<StockRecordMapper, StockRecord> implements StockRecordService {

    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Zssert.checkNonNull(req, "流水写入请求不能为空");
        StockRecord record = req.getStockRecord();
        Zssert.checkNonNull(record, "库存流水不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        // append-only：带 id 即视为更新尝试，直接拒绝，不静默改成插入
        Zssert.check(record.getId() == null, ResultCode.INVALID_PARAMS,
                "库存流水 append-only，不支持更新");
        Zssert.checkStringNotEmpty(record.getCode(), ResultCode.INVALID_PARAMS, "库存流水单号不能为空");

        record.setCreator(req.getOperator().getOperatorName());
        record.setCreatorId(req.getOperator().getOperatorId());
        save(record);
        StockRecordDTO dto = beanConverter.fromStockRecord(record);
        eventProducer.send(CoreEventCode.STOCK_RECORD_CREATED, CoreUpsertedPayload.builder()
                .refType("STOCK_RECORD")
                .refId(record.getId())
                .newValue(dto)
                .operator(req.getOperator())
                .build());
        return UpsertDTO.builder().stockRecord(dto).build();
    }

    @Override
    public IPage<StockRecordDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        return page(PageConverter.toMybatis(req, StockRecord.class), req.toQueryWrapper())
                .convert(beanConverter::fromStockRecord);
    }

    @Override
    public List<StockRecordDTO> list(ListReq req) {
        QueryWrapper<StockRecord> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        return list(wrapper).stream().map(beanConverter::fromStockRecord).toList();
    }

}
