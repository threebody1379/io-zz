package io.zz.wms.core.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.wms.core.domain.Location;
import io.zz.wms.core.domain.Location.LocationType;
import io.zz.wms.core.service.LocationService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** 库位主档接口。 */
@RestController
@RequestMapping("/location")
@RequiredArgsConstructor
public class LocationController {
    private final LocationService locationService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "types", Arrays.stream(LocationType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<LocationService.LocationDTO> page(@RequestBody LocationService.PageReq req) {
        return locationService.page(req);
    }

    @PostMapping("/list")
    public List<LocationService.LocationDTO> list(@RequestBody LocationService.ListReq req) {
        return locationService.list(req);
    }

    @PostMapping("/detail")
    public LocationService.LocationDTO detail(@RequestBody LocationService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return locationService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public LocationService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return locationService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Long warehouseId;
        LocationType type;
        Long zoneId;
        String aisle;
        String rack;
        String level;
        BigDecimal capacityQty;
        BigDecimal capacityWeight;
        BigDecimal capacityVolume;
        String remark;
        EnableEnum status;
        Integer version;
        List<String> updateNullFields;

        public LocationService.UpsertReq toReq(WebOperator operator) {
            return LocationService.UpsertReq.builder()
                    .location(Location.builder()
                            .id(id).code(code).name(name).warehouseId(warehouseId).type(type)
                            .zoneId(zoneId).aisle(aisle).rack(rack).level(level)
                            .capacityQty(capacityQty).capacityWeight(capacityWeight)
                            .capacityVolume(capacityVolume)
                            .remark(remark).status(status).version(version)
                            .build())
                    .updateNullFields(updateNullFields)
                    .scene("更新库位")
                    .operator(operator)
                    .build();
        }
    }
}
