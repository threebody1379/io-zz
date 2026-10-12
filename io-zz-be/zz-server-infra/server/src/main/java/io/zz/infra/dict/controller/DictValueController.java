package io.zz.infra.dict.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.dict.entity.DictValue;
import io.zz.infra.dict.service.DictValueService;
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
@RequestMapping("/dict-value")
@RequiredArgsConstructor
public class DictValueController {
    private final DictValueService dictValueService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> status = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> valueTypes = Arrays.stream(DictValue.ValueType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("status", status, "valueTypes", valueTypes);
    }

    @PostMapping("/page")
    public IPage<DictValueService.DictValueDTO> page(@RequestBody DictValueService.PageReq req) {
        return dictValueService.page(req);
    }

    @PostMapping("/list")
    public List<DictValueService.DictValueDTO> list(@RequestBody DictValueService.ListReq req) {
        return dictValueService.list(req);
    }

    @PostMapping("/detail")
    public DictValueService.DictValueDTO detail(@RequestBody DictValueService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return dictValueService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    /**
     * 树形结构：按 parentId 组装层级，dictId 必填（避免跨字典混树）。
     */
    @PostMapping("/tree")
    public List<DictValueService.DictValueTreeNodeDTO> tree(@RequestBody DictValueService.TreeReq req) {
        return dictValueService.tree(req);
    }

    @PostMapping("/upsert")
    public DictValueService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return dictValueService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long parentId;
        Long dictId;
        String code;
        String value;
        DictValue.ValueType valueType;
        Integer priority;
        EnableEnum status;
        String remark;

        public DictValueService.UpsertReq toReq(WebOperator operator) {
            return DictValueService.UpsertReq.builder()
                    .dictValue(DictValue.builder()
                            .id(id)
                            .parentId(parentId)
                            .dictId(dictId)
                            .code(code)
                            .value(value)
                            .valueType(valueType)
                            .priority(priority)
                            .status(status)
                            .remark(remark)
                            .build())
                    .scene("更新字典取值")
                    .operator(operator)
                    .build();
        }
    }
}
