package io.zz.wms.core.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.wms.core.domain.Zone;
import io.zz.wms.core.service.ZoneService;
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

/** 库区主档接口。 */
@RestController
@RequestMapping("/zone")
@RequiredArgsConstructor
public class ZoneController {
    private final ZoneService zoneService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of("statuses", Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<ZoneService.ZoneDTO> page(@RequestBody ZoneService.PageReq req) {
        return zoneService.page(req);
    }

    @PostMapping("/list")
    public List<ZoneService.ZoneDTO> list(@RequestBody ZoneService.ListReq req) {
        return zoneService.list(req);
    }

    @PostMapping("/detail")
    public ZoneService.ZoneDTO detail(@RequestBody ZoneService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return zoneService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public ZoneService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return zoneService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Long warehouseId;
        String remark;
        EnableEnum status;
        Integer version;
        List<String> updateNullFields;

        public ZoneService.UpsertReq toReq(WebOperator operator) {
            return ZoneService.UpsertReq.builder()
                    .zone(Zone.builder()
                            .id(id).code(code).name(name).warehouseId(warehouseId)
                            .remark(remark).status(status).version(version)
                            .build())
                    .updateNullFields(updateNullFields)
                    .scene("更新库区")
                    .operator(operator)
                    .build();
        }
    }
}
