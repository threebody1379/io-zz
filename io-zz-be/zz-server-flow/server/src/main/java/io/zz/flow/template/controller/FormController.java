package io.zz.flow.template.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.flow.template.entity.Form;
import io.zz.flow.template.entity.FormField;
import io.zz.flow.template.service.FormService;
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
@RequestMapping("/form")
@RequiredArgsConstructor
public class FormController {
    private final FormService formService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "features", Arrays.stream(Form.Feature.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "statuses", Arrays.stream(Form.Status.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.name()).build()).toList(),
                "fieldTypes", Arrays.stream(FormField.Type.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "fieldFeatures", Arrays.stream(FormField.Feature.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<FormService.FormDTO> page(@RequestBody FormService.PageReq req) {
        return formService.page(req);
    }

    @PostMapping("/list")
    public List<FormService.FormDTO> list(@RequestBody FormService.ListReq req) {
        return formService.list(req);
    }

    @PostMapping("/detail")
    public FormService.FormDTO detail(@RequestBody FormService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return formService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public FormService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return formService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody FormService.StatReq req) {
        return formService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String description;
        Integer version;
        Form.Status status;
        Long feature;
        List<FormField> fields;
        Set<Form.Feature> enabledFeatures;
        Set<Form.Feature> disabledFeatures;
        /** 扩展信息（表单设计器等产物统一放在 ext.design = { rule, option }） */
        Map<String, Object> ext;

        public FormService.UpsertReq toReq(WebOperator operator) {
            return FormService.UpsertReq.builder()
                    .form(Form.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .description(description)
                            .version(version)
                            .status(status)
                            .feature(feature)
                            .ext(ext)
                            .build())
                    .fields(fields)
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新表单")
                    .operator(operator)
                    .build();
        }
    }
}
