package io.zz.mdm.foundation.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.foundation.entity.Attr;
import io.zz.mdm.foundation.entity.Attr.AttrType;
import io.zz.mdm.foundation.entity.Attr.ValueType;
import io.zz.mdm.foundation.service.AttrService;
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
import java.util.Set;

/** 通用扩展属性定义：物料 / 供应商共用，type 由请求显式指定。 */
@RestController
@RequestMapping("/attr")
@RequiredArgsConstructor
public class AttrController {

    private final AttrService attrService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "types", Arrays.stream(AttrType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "valueTypes", Arrays.stream(ValueType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "statuses", Arrays.stream(EnableEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<AttrService.AttrDTO> page(@RequestBody AttrService.PageReq req) {
        return attrService.page(requireType(req.getType()), req);
    }

    @PostMapping("/list")
    public List<AttrService.AttrDTO> list(@RequestBody AttrService.ListReq req) {
        return attrService.list(requireType(req.getType()), req);
    }

    @PostMapping("/detail")
    public AttrService.AttrDTO detail(@RequestBody AttrService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return attrService.list(requireType(req.getType()), req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public AttrService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req,
                                        WebOperator operator) {
        AttrType type = requireType(req.getType());
        Set<Attr.Feature> enableFeatures = Boolean.TRUE.equals(req.getIsRequired())
                ? Set.of(Attr.Feature.REQUIRED) : Set.of();
        Set<Attr.Feature> disableFeatures = Boolean.FALSE.equals(req.getIsRequired())
                ? Set.of(Attr.Feature.REQUIRED) : Set.of();
        AttrService.UpsertReq serviceReq = AttrService.UpsertReq.builder()
                .type(type)
                .attr(Attr.builder()
                        .id(req.getId())
                        .code(req.getCode())
                        .name(req.getName())
                        .valueType(req.getValueType())
                        .options(req.getOptions())
                        .priority(req.getPriority())
                        .status(req.getStatus())
                        .build())
                .updateNullFields(req.getUpdateNullFields())
                .enableFeatures(enableFeatures)
                .disableFeatures(disableFeatures)
                .operator(operator)
                .build();
        return attrService.upsert(type, serviceReq);
    }

    private static AttrType requireType(AttrType type) {
        Zssert.checkNonNull(type, "属性类型不能为空");
        return type;
    }

    @Data
    static class UpsertReq {
        AttrType type;
        Long id;
        String code;
        String name;
        ValueType valueType;
        List<Attr.Option> options;
        Boolean isRequired;
        Integer priority;
        EnableEnum status;
        /** 需要显式置空的实体属性名（仅 options 允许） */
        List<String> updateNullFields;
    }
}
