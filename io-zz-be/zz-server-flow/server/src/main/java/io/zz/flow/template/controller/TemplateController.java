package io.zz.flow.template.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.flow.template.entity.Template;
import io.zz.flow.template.service.TemplateService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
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
 * bpmnXml 为流程设计器产物（/upsert 传入保存）；flowableDefId 由手动发布（/deploy）后回写、
 * version 随发布递增，均不通过 /upsert 传入。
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

    /** 按流程编码查询已启用模板，供工单类型绑定后跨服务解析 templateId */
    @PostMapping("/by-code")
    public TemplateVO getByCode(@RequestBody ByCodeReq req) {
        Zssert.checkStringNotEmpty(req.getCode(), "流程编码不能为空");
        return templateService.list(TemplateService.ListReq.builder()
                        .code(req.getCode())
                        .status(Template.Status.ENABLED)
                        .limitSize(1)
                        .build())
                .stream()
                .findFirst()
                .map(e -> TemplateVO.builder()
                        .id(e.getId())
                        .code(e.getCode())
                        .name(e.getName())
                        .status(e.getStatus() == null ? null : e.getStatus().name())
                        .flowableDefId(e.getFlowableDefId())
                        .version(e.getVersion())
                        .build())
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
     * 发布流程：把模板当前的 BPMN 定义部署到 Flowable，并回写 flowableDefId / version。
     * <p>
     * 保存设计（/upsert 带 bpmnXml）只落库不部署，流程定义统一通过本接口手动发布。
     */
    @PostMapping("/deploy")
    public TemplateService.DeployDTO deploy(
            @RequestBody @Validated DeployReq req, WebOperator operator) {
        return templateService.deploy(req.toReq(operator));
    }

    /**
     * 发布请求体
     */
    @Data
    static class DeployReq {
        /** 流程模板ID */
        Long id;

        public TemplateService.DeployReq toReq(WebOperator operator) {
            return TemplateService.DeployReq.builder()
                    .id(id)
                    .operator(operator)
                    .build();
        }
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
        Long ownerPersonId;
        /** 流程管理员姓名 */
        String ownerPersonName;
        /** 本次置位的特性位 */
        Set<Template.Feature> enabledFeatures;
        /** 本次清除的特性位 */
        Set<Template.Feature> disabledFeatures;
        /**
         * BPMN 2.0 流程定义 XML（流程设计器保存时传入；flowableDefId 由部署后回写，不接受传入）
         */
        String bpmnXml;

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
                            .ownerPersonId(ownerPersonId)
                            .ownerPersonName(ownerPersonName)
                            .bpmnXml(bpmnXml)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新流程")
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class ByCodeReq {
        private String code;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    static class TemplateVO {
        private Long id;
        private String code;
        private String name;
        private String status;
        private String flowableDefId;
        private Integer version;
    }
}
