package io.zz.ecs.wms.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.wms.dao.WarehouseMapper;
import io.zz.ecs.wms.entity.Warehouse;
import io.zz.ecs.wms.service.BeanConverter;
import io.zz.ecs.wms.service.WarehouseService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 仓库维护：code 唯一且创建后不可变。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WarehouseServiceImpl extends ServiceImpl<WarehouseMapper, Warehouse> implements WarehouseService {

    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Warehouse warehouse = req.getWarehouse();
        Zssert.checkNonNull(warehouse, "仓库不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(warehouse.getName(), "仓库名称不能为空");

        WarehouseDTO exist = Optional.ofNullable(warehouse.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (warehouse.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "仓库不存在");
        }

        if (warehouse.getType() == null) {
            warehouse.setType("SELF");
        }
        if (warehouse.getStatus() == null) {
            warehouse.setStatus(EnableEnum.ENABLE);
        }

        if (warehouse.getId() == null) {
            if (warehouse.getCode() != null) {
                Zssert.check(count(Wrappers.<Warehouse>lambdaQuery()
                        .eq(Warehouse::getCode, warehouse.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "仓库编码[{}]已存在", warehouse.getCode());
            } else {
                warehouse.setCode(IdWorker.getIdStr(Warehouse.class));
            }
            warehouse.setCreator(req.getOperator().getOperatorName());
            warehouse.setCreatorId(req.getOperator().getOperatorId());
            warehouse.setModifier(req.getOperator().getOperatorName());
            warehouse.setModifierId(req.getOperator().getOperatorId());
            save(warehouse);
        } else {
            // 编码创建后不可变
            warehouse.setCode(exist.getCode());
            warehouse.setModifier(req.getOperator().getOperatorName());
            warehouse.setModifierId(req.getOperator().getOperatorId());
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            if (MybatisPlusHelper.nonNullContent(warehouse, "id")) {
                updateById(warehouse);
            }
        }

        WarehouseDTO upserted = list(ListReq.builder().id(warehouse.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .warehouse(upserted)
                .build();
    }

    @Override
    public IPage<WarehouseDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Warehouse> wrapper = req.toQueryWrapper();
        IPage<Warehouse> page = page(PageConverter.toMybatis(req, Warehouse.class), wrapper);
        return page.convert(beanConverter::fromWarehouse);
    }

    @Override
    public List<WarehouseDTO> list(ListReq req) {
        QueryWrapper<Warehouse> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromWarehouse)
                .collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Warehouse.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }
}
