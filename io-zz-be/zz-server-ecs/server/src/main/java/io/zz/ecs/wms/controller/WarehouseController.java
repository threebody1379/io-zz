package io.zz.ecs.wms.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.wms.entity.Warehouse;
import io.zz.ecs.wms.service.WarehouseService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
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

/**
 * 仓库管理端接口。
 */
@RestController
@RequestMapping("/wms/warehouse")
@RequiredArgsConstructor
public class WarehouseController {
    private final WarehouseService warehouseService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> types = List.of(
                WebOption.builder().code("SELF").name("自有仓").build(),
                WebOption.builder().code("THIRD_PARTY").name("第三方仓").build(),
                WebOption.builder().code("STORE").name("门店仓").build());
        return Map.of("statuses", statuses, "types", types);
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

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody WarehouseService.StatReq req) {
        return warehouseService.stat(req);
    }

    @PostMapping("/upsert")
    public WarehouseService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return warehouseService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String type;
        String province;
        String city;
        String district;
        String address;
        String contactName;
        String contactPhone;
        EnableEnum status;
        Long orgId;
        String orgName;

        public WarehouseService.UpsertReq toReq(WebOperator operator) {
            return WarehouseService.UpsertReq.builder()
                    .warehouse(Warehouse.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .type(type)
                            .province(province)
                            .city(city)
                            .district(district)
                            .address(address)
                            .contactName(contactName)
                            .contactPhone(contactPhone)
                            .status(status)
                            .orgId(orgId)
                            .orgName(orgName)
                            .build())
                    .scene("更新仓库")
                    .operator(operator)
                    .build();
        }
    }
}
