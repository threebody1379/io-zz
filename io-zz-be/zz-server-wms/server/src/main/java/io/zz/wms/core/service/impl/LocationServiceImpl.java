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
import io.zz.wms.core.dao.LocationMapper;
import io.zz.wms.core.dao.WarehouseMapper;
import io.zz.wms.core.dao.ZoneMapper;
import io.zz.wms.core.domain.Location;
import io.zz.wms.core.domain.Location.LocationType;
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.domain.Warehouse;
import io.zz.wms.core.domain.Zone;
import io.zz.wms.core.event.inner.CoreEventCode;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.core.service.BeanConverter;
import io.zz.wms.core.service.LocationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class LocationServiceImpl extends ServiceImpl<LocationMapper, Location> implements LocationService {

    private static final Set<String> NULLABLE_FIELDS = Set.of(
            "remark", "zoneId", "capacityQty", "capacityWeight", "capacityVolume");

    private final BeanConverter beanConverter;
    private final SeqnoClient seqnoClient;
    private final WarehouseMapper warehouseMapper;
    private final ZoneMapper zoneMapper;
    private final EventProducer eventProducer;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Location location = req.getLocation();
        Zssert.checkNonNull(location, "库位不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(location.getName(), ResultCode.INVALID_PARAMS, "库位名称不能为空");
        location.setName(location.getName().trim());

        LocationDTO exist = location.getId() == null ? null
                : list(ListReq.builder().id(location.getId()).build()).stream().findFirst().orElse(null);
        Zssert.check(location.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "库位不存在");
        boolean nonNullContent = exist != null && MybatisPlusHelper.nonNullContent(location, "id", "version");
        List<String> nullFields = req.getUpdateNullFields() == null
                ? new ArrayList<>() : new ArrayList<>(req.getUpdateNullFields());
        boolean nullPayload = !nullFields.isEmpty();

        Long warehouseId = Optional.ofNullable(location.getWarehouseId())
                .orElse(exist == null ? null : exist.getWarehouseId());
        Zssert.checkNonNull(warehouseId, ResultCode.INVALID_PARAMS, "所属仓库不能为空");
        if (exist != null) {
            Zssert.check(Objects.equals(warehouseId, exist.getWarehouseId()), ResultCode.INVALID_PARAMS,
                    "库位所属仓库不可修改，跨仓搬迁必须走 LOCATION_MOVE 流水");
        }
        Warehouse warehouse = warehouseMapper.selectById(warehouseId);
        Zssert.checkNonNull(warehouse, ResultCode.ENTITY_NOT_FOUND, "仓库不存在");
        Zssert.check(warehouse.getStatus() != EnableEnum.DISABLE, ResultCode.INVALID_PARAMS, "仓库已停用");
        location.setWarehouseId(warehouseId);
        location.setWarehouseName(warehouse.getName());

        if (location.getZoneId() != null) {
            Zone zone = zoneMapper.selectById(location.getZoneId());
            Zssert.checkNonNull(zone, ResultCode.ENTITY_NOT_FOUND, "库区不存在");
            Zssert.check(Objects.equals(zone.getWarehouseId(), warehouseId), ResultCode.INVALID_PARAMS,
                    "库区与库位不属于同一仓库");
            Zssert.check(zone.getStatus() != EnableEnum.DISABLE, ResultCode.INVALID_PARAMS, "库区已停用");
            location.setZoneCode(zone.getCode());
            location.setZoneName(zone.getName());
        } else {
            location.setZoneCode("");
            location.setZoneName("");
        }
        checkCapacity(location.getCapacityQty());
        checkCapacity(location.getCapacityWeight());
        checkCapacity(location.getCapacityVolume());

        LocationType type = Optional.ofNullable(location.getType())
                .orElse(exist == null ? LocationType.NORMAL : exist.getType());
        location.setType(type);
        if (type == LocationType.STAGING) {
            Zssert.check(count(Wrappers.<Location>lambdaQuery()
                            .eq(Location::getWarehouseId, warehouseId)
                            .eq(Location::getType, LocationType.STAGING)
                            .ne(exist != null, Location::getId, exist == null ? null : exist.getId())) == 0,
                    ResultCode.INVALID_PARAMS, "仓库已存在收货暂存位，每个仓库只允许一个 STAGING 库位");
        }
        EnableEnum status = Optional.ofNullable(location.getStatus())
                .orElse(exist == null ? EnableEnum.ENABLE : exist.getStatus());
        location.setStatus(status);

        boolean isChanged;
        if (exist == null) {
            if (StringUtils.isBlank(location.getCode())) {
                location.setCode(seqnoClient.next(Location.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<Location>lambdaQuery()
                            .eq(Location::getWarehouseId, warehouseId)
                            .eq(Location::getCode, location.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "仓库内库位编码[{}]已存在", location.getCode());
            location.setVersion(null);
            location.setCreator(req.getOperator().getOperatorName());
            location.setCreatorId(req.getOperator().getOperatorId());
            location.setModifier(req.getOperator().getOperatorName());
            location.setModifierId(req.getOperator().getOperatorId());
            try {
                save(location);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("仓库内库位编码[{}]已存在", location.getCode());
            }
            isChanged = true;
        } else {
            Zssert.checkNonNull(location.getVersion(), ResultCode.INVALID_PARAMS,
                    "更新库位必须携带version（列表/详情返回的版本号）");
            if (nonNullContent || nullPayload) {
                boolean locked = update(Wrappers.<Location>lambdaUpdate()
                        .eq(Location::getId, location.getId())
                        .eq(Location::getVersion, location.getVersion())
                        .set(Location::getVersion, location.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "库位已被他人修改，请刷新后重试");
            }
            location.setVersion(null);
            location.setCode(exist.getCode());
            location.setModifier(req.getOperator().getOperatorName());
            location.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(location);
            if (nullPayload) {
                UpdateWrapper<Location> nullUpdater = Wrappers.<Location>update().eq("id", location.getId());
                nullFields.forEach(field -> {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Location.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        LocationDTO upserted = list(ListReq.builder().id(location.getId()).build()).stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged && !Objects.equals(exist, upserted)) {
            eventProducer.send(CoreEventCode.LOCATION_UPSERTED, CoreUpsertedPayload.builder()
                    .refType(Log.RefType.LOCATION.name())
                    .refId(upserted.getId())
                    .newValue(upserted).oldValue(exist).operator(req.getOperator())
                    .build());
        }
        return UpsertDTO.builder().location(upserted).build();
    }

    private void checkCapacity(BigDecimal value) {
        Zssert.check(value == null || value.compareTo(BigDecimal.ZERO) >= 0,
                ResultCode.INVALID_PARAMS, "库位容量上限不能为负数");
    }

    @Override
    public IPage<LocationDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        return page(PageConverter.toMybatis(req, Location.class), req.toQueryWrapper())
                .convert(beanConverter::fromLocation);
    }

    @Override
    public List<LocationDTO> list(ListReq req) {
        QueryWrapper<Location> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        return list(wrapper).stream().map(beanConverter::fromLocation).toList();
    }
}
