package io.zz.wms.core.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.dao.LocationMapper;
import io.zz.wms.core.dao.WarehouseMapper;
import io.zz.wms.core.dao.ZoneMapper;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.Location;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.domain.Warehouse;
import io.zz.wms.core.domain.Zone;
import io.zz.wms.core.event.inner.CoreEventCode;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.core.service.BeanConverter;
import io.zz.wms.core.service.WarehouseService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class WarehouseServiceImpl extends ServiceImpl<WarehouseMapper, Warehouse> implements WarehouseService {

    private static final Set<String> NULLABLE_FIELDS = Set.of("remark");

    private final BeanConverter beanConverter;
    private final SeqnoClient seqnoClient;
    private final ZoneMapper zoneMapper;
    private final LocationMapper locationMapper;
    private final LpnMapper lpnMapper;
    private final EventProducer eventProducer;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Warehouse warehouse = req.getWarehouse();
        Zssert.checkNonNull(warehouse, "仓库不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(warehouse.getName(), ResultCode.INVALID_PARAMS, "仓库名称不能为空");
        warehouse.setName(warehouse.getName().trim());

        WarehouseDTO exist = warehouse.getId() == null ? null
                : list(ListReq.builder().id(warehouse.getId()).build()).stream().findFirst().orElse(null);
        Zssert.check(warehouse.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "仓库不存在");
        // 回填 modifier / version 前判定
        boolean nonNullContent = exist != null && MybatisPlusHelper.nonNullContent(warehouse, "id", "version");
        List<String> nullFields = req.getUpdateNullFields() == null
                ? new ArrayList<>() : new ArrayList<>(req.getUpdateNullFields());
        boolean nullPayload = !nullFields.isEmpty();

        EnableEnum status = Optional.ofNullable(warehouse.getStatus())
                .orElse(exist == null ? EnableEnum.ENABLE : exist.getStatus());
        warehouse.setStatus(status);
        if (exist != null && status == EnableEnum.DISABLE) {
            Zssert.check(zoneMapper.selectCount(Wrappers.<Zone>lambdaQuery()
                            .eq(Zone::getWarehouseId, exist.getId())
                            .eq(Zone::getStatus, EnableEnum.ENABLE)) == 0,
                    ResultCode.INVALID_PARAMS, "仓库下仍有启用库区，不能停用");
            Zssert.check(locationMapper.selectCount(Wrappers.<Location>lambdaQuery()
                            .eq(Location::getWarehouseId, exist.getId())
                            .eq(Location::getStatus, EnableEnum.ENABLE)) == 0,
                    ResultCode.INVALID_PARAMS, "仓库下仍有启用库位，不能停用");
            Zssert.check(lpnMapper.selectCount(Wrappers.<Lpn>lambdaQuery()
                            .eq(Lpn::getWarehouseId, exist.getId())) == 0,
                    ResultCode.INVALID_PARAMS, "仓库下仍有库存 LPN，不能停用");
        }

        boolean isChanged;
        if (exist == null) {
            if (StringUtils.isBlank(warehouse.getCode())) {
                warehouse.setCode(seqnoClient.next(Warehouse.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<Warehouse>lambdaQuery().eq(Warehouse::getCode, warehouse.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "仓库编码[{}]已存在", warehouse.getCode());
            warehouse.setVersion(null);
            warehouse.setCreator(req.getOperator().getOperatorName());
            warehouse.setCreatorId(req.getOperator().getOperatorId());
            warehouse.setModifier(req.getOperator().getOperatorName());
            warehouse.setModifierId(req.getOperator().getOperatorId());
            try {
                save(warehouse);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("仓库编码[{}]已存在", warehouse.getCode());
            }
            isChanged = true;
        } else {
            Zssert.checkNonNull(warehouse.getVersion(), ResultCode.INVALID_PARAMS,
                    "更新仓库必须携带version（列表/详情返回的版本号）");
            if (nonNullContent || nullPayload) {
                boolean locked = update(Wrappers.<Warehouse>lambdaUpdate()
                        .eq(Warehouse::getId, warehouse.getId())
                        .eq(Warehouse::getVersion, warehouse.getVersion())
                        .set(Warehouse::getVersion, warehouse.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "仓库已被他人修改，请刷新后重试");
            }
            warehouse.setVersion(null);
            warehouse.setCode(exist.getCode());
            warehouse.setModifier(req.getOperator().getOperatorName());
            warehouse.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(warehouse);
            if (nullPayload) {
                UpdateWrapper<Warehouse> nullUpdater = Wrappers.<Warehouse>update().eq("id", warehouse.getId());
                nullFields.forEach(field -> {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Warehouse.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        WarehouseDTO upserted = list(ListReq.builder().id(warehouse.getId()).build()).stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged && !Objects.equals(exist, upserted)) {
            eventProducer.send(CoreEventCode.WAREHOUSE_UPSERTED, CoreUpsertedPayload.builder()
                    .refType(Log.RefType.WAREHOUSE.name())
                    .refId(upserted.getId())
                    .newValue(upserted).oldValue(exist).operator(req.getOperator())
                    .build());
        }
        return UpsertDTO.builder().warehouse(upserted).build();
    }

    @Override
    public IPage<WarehouseDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        return page(PageConverter.toMybatis(req, Warehouse.class), req.toQueryWrapper())
                .convert(beanConverter::fromWarehouse);
    }

    @Override
    public List<WarehouseDTO> list(ListReq req) {
        QueryWrapper<Warehouse> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        return list(wrapper).stream().map(beanConverter::fromWarehouse).toList();
    }
}
