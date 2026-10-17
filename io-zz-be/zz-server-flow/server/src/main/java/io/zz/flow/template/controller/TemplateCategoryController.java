package io.zz.flow.template.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.flow.template.entity.TemplateCategory;
import io.zz.flow.template.service.TemplateCategoryService;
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
 * 流程分类（树形）管理端接口。
 * <p>
 * 分类为租户内树形基础数据：/tree 一次性返回全量树（默认按 priority 排序）；
 * /upsert 编辑时支持变更上级分类，后端负责防环与子树 idPath 级联刷新。
 */
@RestController
@RequestMapping("/template-category")
@RequiredArgsConstructor
public class TemplateCategoryController {
    private final TemplateCategoryService templateCategoryService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<TemplateCategoryService.TemplateCategoryDTO> page(
            @RequestBody TemplateCategoryService.PageReq req) {
        return templateCategoryService.page(req);
    }

    @PostMapping("/list")
    public List<TemplateCategoryService.TemplateCategoryDTO> list(
            @RequestBody TemplateCategoryService.ListReq req) {
        return templateCategoryService.list(req);
    }

    @PostMapping("/detail")
    public TemplateCategoryService.TemplateCategoryDTO detail(
            @RequestBody TemplateCategoryService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return templateCategoryService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/tree")
    public List<TemplateCategoryService.TemplateCategoryTreeNodeDTO> tree(
            @RequestBody TemplateCategoryService.TreeReq req) {
        return templateCategoryService.tree(req);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody TemplateCategoryService.StatReq req) {
        return templateCategoryService.stat(req);
    }

    @PostMapping("/upsert")
    public TemplateCategoryService.UpsertDTO upsert(
            @RequestBody @Validated UpsertReq req, WebOperator operator) {
        return templateCategoryService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        /** 上级分类ID，不传/为空表示顶级分类 */
        Long parentId;
        /** 显示顺序（升序） */
        Integer priority;
        EnableEnum status;

        public TemplateCategoryService.UpsertReq toReq(WebOperator operator) {
            return TemplateCategoryService.UpsertReq.builder()
                    .category(TemplateCategory.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .parentId(parentId)
                            .priority(priority)
                            .status(status)
                            .build())
                    .scene("更新流程分类")
                    .operator(operator)
                    .build();
        }
    }
}
