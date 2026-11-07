package io.zz.ecs.wms.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.wms.dao.StockRecordMapper;
import io.zz.ecs.wms.entity.StockRecord.StockBizType;
import io.zz.ecs.wms.entity.StockRecord;
import io.zz.ecs.wms.service.BeanConverter;
import io.zz.ecs.wms.service.StockRecordService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 出入库流水：append-only。
 * <p>
 * 台账数量变更统一在 InventoryService.process 中经 applyQty 原子完成；
 * 本服务仅负责查询与「写流水」（前后快照由库存处理器提供），不二次改台账。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockRecordServiceImpl extends ServiceImpl<StockRecordMapper, StockRecord> implements StockRecordService {

    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public RecordDTO record(RecordReq req) {
        Zssert.checkNonNull(req.getWarehouseId(), "仓库不能为空");
        Zssert.checkNonNull(req.getSkuId(), "商品SKU不能为空");
        Zssert.checkNonNull(req.getBizType(), "业务类型不能为空");
        Zssert.checkNonNull(req.getDirection(), "方向不能为空");
        Zssert.checkNonNull(req.getChangeQty(), "变动数量不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        StockRecord record = StockRecord.builder()
                .code(IdWorker.getIdStr(StockRecord.class))
                .warehouseId(req.getWarehouseId())
                .warehouseName(req.getWarehouseName())
                .skuId(req.getSkuId())
                .skuCode(req.getSkuCode())
                .skuName(req.getSkuName())
                .bizType(req.getBizType())
                .direction(req.getDirection())
                .changeQty(req.getChangeQty())
                .availableBefore(req.getAvailableBefore())
                .availableAfter(req.getAvailableAfter())
                .lockedBefore(req.getLockedBefore())
                .lockedAfter(req.getLockedAfter())
                .relatedOrderNo(req.getBizNo())
                .remark(req.getRemark())
                .creator(req.getOperator().getOperatorName())
                .creatorId(req.getOperator().getOperatorId())
                .build();
        save(record);

        return RecordDTO.builder()
                .stockRecord(beanConverter.fromStockRecord(record))
                .build();
    }

    @Override
    public boolean existsByBiz(Long warehouseId, Long skuId, StockBizType bizType, String bizNo) {
        if (!StringUtils.hasText(bizNo)) {
            return false;
        }
        return lambdaQuery()
                .eq(StockRecord::getWarehouseId, warehouseId)
                .eq(StockRecord::getSkuId, skuId)
                .eq(bizType != null, StockRecord::getBizType, bizType)
                .eq(StockRecord::getRelatedOrderNo, bizNo)
                .exists();
    }

    @Override
    public IPage<StockRecordDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<StockRecord> wrapper = req.toQueryWrapper();
        IPage<StockRecord> page = page(PageConverter.toMybatis(req, StockRecord.class), wrapper);
        return page.convert(beanConverter::fromStockRecord);
    }

    @Override
    public List<StockRecordDTO> list(ListReq req) {
        QueryWrapper<StockRecord> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromStockRecord)
                .collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(StockRecord.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }
}
