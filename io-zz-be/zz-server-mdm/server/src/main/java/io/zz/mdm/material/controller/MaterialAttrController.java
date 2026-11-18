package io.zz.mdm.material.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.material.entity.MaterialAttr.AttrTypeEnum;
import io.zz.mdm.material.entity.MaterialAttr;
import io.zz.mdm.material.service.MaterialAttrService;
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

@RestController
@RequestMapping("/material-attr")
@RequiredArgsConstructor
public class MaterialAttrController {
    private final MaterialAttrService attrService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> types = Arrays.stream(AttrTypeEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("types", types, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<MaterialAttrService.MaterialAttrDTO> page(@RequestBody MaterialAttrService.PageReq req) {
        return attrService.page(req);
    }

    @PostMapping("/list")
    public List<MaterialAttrService.MaterialAttrDTO> list(@RequestBody MaterialAttrService.ListReq req) {
        return attrService.list(req);
    }

    @PostMapping("/detail")
    public MaterialAttrService.MaterialAttrDTO detail(@RequestBody MaterialAttrService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return attrService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public MaterialAttrService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return attrService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        AttrTypeEnum type;
        List<MaterialAttr.Option> options;
        Boolean isRequired;
        Integer priority;
        EnableEnum status;
        /** 需要显式置空的实体属性名（仅 options 可置空） */
        List<String> updateNullFields;

        public MaterialAttrService.UpsertReq toReq(WebOperator operator) {
            // isRequired 落库为 feature 位，这里转换成「开启 / 关闭」两个集合
            Set<MaterialAttr.Feature> enableFeatures = Boolean.TRUE.equals(isRequired)
                    ? Set.of(MaterialAttr.Feature.REQUIRED) : Set.of();
            Set<MaterialAttr.Feature> disableFeatures = Boolean.FALSE.equals(isRequired)
                    ? Set.of(MaterialAttr.Feature.REQUIRED) : Set.of();
            return MaterialAttrService.UpsertReq.builder()
                    .attr(MaterialAttr.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .type(type)
                            .options(options)
                            .priority(priority)
                            .status(status)
                            .build())
                    .updateNullFields(updateNullFields)
                    .enableFeatures(enableFeatures)
                    .disableFeatures(disableFeatures)
                    .operator(operator)
                    .build();
        }
    }
}
