package io.zz.mdm.material.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.material.entity.Unit.DimensionEnum;
import io.zz.mdm.material.entity.Unit;
import io.zz.mdm.material.service.UnitService;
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

@RestController
@RequestMapping("/unit")
@RequiredArgsConstructor
public class UnitController {
    private final UnitService unitService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> dimensions = Arrays.stream(DimensionEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("dimensions", dimensions, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<UnitService.UnitDTO> page(@RequestBody UnitService.PageReq req) {
        return unitService.page(req);
    }

    @PostMapping("/list")
    public List<UnitService.UnitDTO> list(@RequestBody UnitService.ListReq req) {
        return unitService.list(req);
    }

    @PostMapping("/detail")
    public UnitService.UnitDTO detail(@RequestBody UnitService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return unitService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public UnitService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return unitService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String symbol;
        DimensionEnum dimension;
        Integer decimalPlaces;
        EnableEnum status;
        /** 需要显式置空的实体属性名（单位无可置空业务列，传值会直接报错） */
        List<String> updateNullFields;

        public UnitService.UpsertReq toReq(WebOperator operator) {
            return UnitService.UpsertReq.builder()
                    .unit(Unit.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .symbol(symbol)
                            .dimension(dimension)
                            .decimalPlaces(decimalPlaces)
                            .status(status)
                            .build())
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }
}
