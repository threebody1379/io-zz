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
import io.zz.wms.core.domain.Log;
import io.zz.wms.core.domain.Warehouse;
import io.zz.wms.core.domain.Zone;
import io.zz.wms.core.event.inner.CoreEventCode;
import io.zz.wms.core.event.inner.payload.CoreUpsertedPayload;
import io.zz.wms.core.service.BeanConverter;
import io.zz.wms.core.service.ZoneService;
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
public class ZoneServiceImpl extends ServiceImpl<ZoneMapper, Zone> implements ZoneService {

    private static final Set<String> NULLABLE_FIELDS = Set.of("remark");

    private final BeanConverter beanConverter;
    private final SeqnoClient seqnoClient;
    private final WarehouseMapper warehouseMapper;
    private final LocationMapper locationMapper;
    private final EventProducer eventProducer;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Zone zone = req.getZone();
        Zssert.checkNonNull(zone, "库区不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(zone.getName(), ResultCode.INVALID_PARAMS, "库区名称不能为空");
        zone.setName(zone.getName().trim());

        ZoneDTO exist = zone.getId() == null ? null
                : list(ListReq.builder().id(zone.getId()).build()).stream().findFirst().orElse(null);
        Zssert.check(zone.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "库区不存在");
        boolean nonNullContent = exist != null && MybatisPlusHelper.nonNullContent(zone, "id", "version");
        List<String> nullFields = req.getUpdateNullFields() == null
                ? new ArrayList<>() : new ArrayList<>(req.getUpdateNullFields());
        boolean nullPayload = !nullFields.isEmpty();

        Long warehouseId = Optional.ofNullable(zone.getWarehouseId())
                .orElse(exist == null ? null : exist.getWarehouseId());
        Zssert.checkNonNull(warehouseId, ResultCode.INVALID_PARAMS, "所属仓库不能为空");
        if (exist != null) {
            Zssert.check(Objects.equals(warehouseId, exist.getWarehouseId()), ResultCode.INVALID_PARAMS,
                    "库区所属仓库不可修改");
        }
        Warehouse warehouse = warehouseMapper.selectById(warehouseId);
        Zssert.checkNonNull(warehouse, ResultCode.ENTITY_NOT_FOUND, "仓库不存在");
        Zssert.check(warehouse.getStatus() != EnableEnum.DISABLE, ResultCode.INVALID_PARAMS, "仓库已停用");
        zone.setWarehouseId(warehouseId);
        zone.setWarehouseName(warehouse.getName());

        EnableEnum status = Optional.ofNullable(zone.getStatus())
                .orElse(exist == null ? EnableEnum.ENABLE : exist.getStatus());
        zone.setStatus(status);
        if (exist != null && status == EnableEnum.DISABLE) {
            Zssert.check(locationMapper.selectCount(Wrappers.<Location>lambdaQuery()
                            .eq(Location::getZoneId, exist.getId())
                            .eq(Location::getStatus, EnableEnum.ENABLE)) == 0,
                    ResultCode.INVALID_PARAMS, "库区下仍有启用库位，不能停用");
        }

        boolean isChanged;
        if (exist == null) {
            if (StringUtils.isBlank(zone.getCode())) {
                zone.setCode(seqnoClient.next(Zone.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<Zone>lambdaQuery()
                            .eq(Zone::getWarehouseId, warehouseId)
                            .eq(Zone::getCode, zone.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "仓库内库区编码[{}]已存在", zone.getCode());
            zone.setVersion(null);
            zone.setCreator(req.getOperator().getOperatorName());
            zone.setCreatorId(req.getOperator().getOperatorId());
            zone.setModifier(req.getOperator().getOperatorName());
            zone.setModifierId(req.getOperator().getOperatorId());
            try {
                save(zone);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("仓库内库区编码[{}]已存在", zone.getCode());
            }
            isChanged = true;
        } else {
            Zssert.checkNonNull(zone.getVersion(), ResultCode.INVALID_PARAMS,
                    "更新库区必须携带version（列表/详情返回的版本号）");
            if (nonNullContent || nullPayload) {
                boolean locked = update(Wrappers.<Zone>lambdaUpdate()
                        .eq(Zone::getId, zone.getId())
                        .eq(Zone::getVersion, zone.getVersion())
                        .set(Zone::getVersion, zone.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "库区已被他人修改，请刷新后重试");
            }
            zone.setVersion(null);
            zone.setCode(exist.getCode());
            zone.setModifier(req.getOperator().getOperatorName());
            zone.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(zone);
            if (nullPayload) {
                UpdateWrapper<Zone> nullUpdater = Wrappers.<Zone>update().eq("id", zone.getId());
                nullFields.forEach(field -> {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Zone.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        ZoneDTO upserted = list(ListReq.builder().id(zone.getId()).build()).stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged && !Objects.equals(exist, upserted)) {
            eventProducer.send(CoreEventCode.ZONE_UPSERTED, CoreUpsertedPayload.builder()
                    .refType(Log.RefType.ZONE.name())
                    .refId(upserted.getId())
                    .newValue(upserted).oldValue(exist).operator(req.getOperator())
                    .build());
        }
        return UpsertDTO.builder().zone(upserted).build();
    }

    @Override
    public IPage<ZoneDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        return page(PageConverter.toMybatis(req, Zone.class), req.toQueryWrapper())
                .convert(beanConverter::fromZone);
    }

    @Override
    public List<ZoneDTO> list(ListReq req) {
        QueryWrapper<Zone> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        return list(wrapper).stream().map(beanConverter::fromZone).toList();
    }
}
