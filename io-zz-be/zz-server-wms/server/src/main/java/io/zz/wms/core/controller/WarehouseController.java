package io.zz.wms.core.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.wms.core.domain.Warehouse;
import io.zz.wms.core.domain.Warehouse.WarehouseType;
import io.zz.wms.core.service.WarehouseService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** 仓库主档接口；服务内路径 /warehouse/**，网关前缀 /wms/**。 */
@RestController
@RequestMapping("/warehouse")
@RequiredArgsConstructor
public class WarehouseController {
    private final WarehouseService warehouseService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "types", Arrays.stream(WarehouseType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<WarehouseService.WarehouseDTO> page(@RequestBody WarehouseService.PageReq req) {
        return warehouseService.page(req);
    }

    @PostMapping("/list")
    public List<WarehouseService.WarehouseDTO> list(@RequestBody WarehouseService.ListReq req) {
        return warehouseService.list(req);
    }

    @PostMapping("/detail")
    public WarehouseService.WarehouseDTO detail(@RequestBody WarehouseService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return warehouseService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public WarehouseService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return warehouseService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        WarehouseType type;
        String province;
        String city;
        String district;
        String address;
        String contactName;
        String contactPhone;
        String remark;
        EnableEnum status;
        Integer version;
        List<String> updateNullFields;

        public WarehouseService.UpsertReq toReq(WebOperator operator) {
            return WarehouseService.UpsertReq.builder()
                    .warehouse(Warehouse.builder()
                            .id(id).code(code).name(name).type(type)
                            .province(province).city(city).district(district).address(address)
                            .contactName(contactName).contactPhone(contactPhone)
                            .remark(remark).status(status).version(version)
                            .build())
                    .updateNullFields(updateNullFields)
                    .scene("更新仓库")
                    .operator(operator)
                    .build();
        }
    }
}
