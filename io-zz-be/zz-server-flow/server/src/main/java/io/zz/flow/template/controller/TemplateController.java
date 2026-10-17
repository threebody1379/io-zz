package io.zz.flow.template.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.flow.template.entity.Template;
import io.zz.flow.template.service.TemplateService;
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

/**
 * 审批流程定义（模板）管理端接口。
 * <p>
 * 模板为扁平单表：归属某个流程分类（categoryId 必填），可关联表单（formId 可选）；
 * flowableDefId 由流程部署后回写、version 随发布递增，均不通过 /upsert 传入。
 */
@RestController
@RequestMapping("/template")
@RequiredArgsConstructor
public class TemplateController {
    private final TemplateService templateService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "statuses", Arrays.stream(Template.Status.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.name()).build()).toList(),
                "startScopes", Arrays.stream(Template.StartScopeEnum.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "features", Arrays.stream(Template.Feature.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<TemplateService.TemplateDTO> page(
            @RequestBody TemplateService.PageReq req) {
        return templateService.page(req);
    }

    @PostMapping("/list")
    public List<TemplateService.TemplateDTO> list(
            @RequestBody TemplateService.ListReq req) {
        return templateService.list(req);
    }

    @PostMapping("/detail")
    public TemplateService.TemplateDTO detail(
            @RequestBody TemplateService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return templateService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody TemplateService.StatReq req) {
        return templateService.stat(req);
    }

    @PostMapping("/upsert")
    public TemplateService.UpsertDTO upsert(
            @RequestBody @Validated UpsertReq req, WebOperator operator) {
        return templateService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        /** 所属流程分类ID（必填） */
        Long categoryId;
        String code;
        String name;
        String description;
        String icon;
        /** 关联表单ID（可选） */
        Long formId;
        /** 显示顺序（升序） */
        Integer priority;
        Template.Status status;
        Template.StartScopeEnum startScope;
        /** 自定义数据范围ID列表（startScope 为 CUSTOM_ORG/CUSTOM_USER 时必填） */
        List<Long> dataScopeIds;
        /** 流程管理员ID */
        Long ownerId;
        /** 流程管理员姓名 */
        String ownerName;
        /** 本次置位的特性位 */
        Set<Template.Feature> enabledFeatures;
        /** 本次清除的特性位 */
        Set<Template.Feature> disabledFeatures;

        public TemplateService.UpsertReq toReq(WebOperator operator) {
            return TemplateService.UpsertReq.builder()
                    .template(Template.builder()
                            .id(id)
                            .categoryId(categoryId)
                            .code(code)
                            .name(name)
                            .description(description)
                            .icon(icon)
                            .formId(formId)
                            .priority(priority)
                            .status(status)
                            .startScope(startScope)
                            .dataScopeIds(dataScopeIds)
                            .ownerId(ownerId)
                            .ownerName(ownerName)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新流程")
                    .operator(operator)
                    .build();
        }
    }
}
