package io.zz.mdm.foundation.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.foundation.entity.Category;
import io.zz.mdm.foundation.entity.Category.CategoryType;
import io.zz.mdm.foundation.service.CategoryService;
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

/** 通用分类管理：物料 / 供应商共用，type 由请求显式指定。 */
@RestController
@RequestMapping("/category")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryService categoryService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> types = Arrays.stream(CategoryType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("types", types, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<CategoryService.CategoryDTO> page(@RequestBody CategoryService.PageReq req) {
        return categoryService.page(requireType(req.getType()), req);
    }

    @PostMapping("/list")
    public List<CategoryService.CategoryDTO> list(@RequestBody CategoryService.ListReq req) {
        return categoryService.list(requireType(req.getType()), req);
    }

    @PostMapping("/tree")
    public List<CategoryService.CategoryTreeNodeDTO> tree(@RequestBody CategoryService.TreeReq req) {
        return categoryService.tree(requireType(req.getType()), req);
    }

    @PostMapping("/detail")
    public CategoryService.CategoryDTO detail(@RequestBody CategoryService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return categoryService.list(requireType(req.getType()), req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public CategoryService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req,
                                            WebOperator operator) {
        CategoryType type = requireType(req.getType());
        CategoryService.UpsertReq serviceReq = CategoryService.UpsertReq.builder()
                .type(type)
                .category(Category.builder()
                        .id(req.getId())
                        .code(req.getCode())
                        .name(req.getName())
                        .parentId(req.getParentId())
                        .priority(req.getPriority())
                        .status(req.getStatus())
                        .build())
                .updateNullFields(req.getUpdateNullFields())
                .operator(operator)
                .build();
        return categoryService.upsert(type, serviceReq);
    }

    private static CategoryType requireType(CategoryType type) {
        Zssert.checkNonNull(type, "分类类型不能为空");
        return type;
    }

    @Data
    static class UpsertReq {
        CategoryType type;
        Long id;
        String code;
        String name;
        Long parentId;
        Integer priority;
        EnableEnum status;
        /** 需要显式置空的实体属性名（分类无可置空业务列，传值会直接报错） */
        List<String> updateNullFields;
    }
}
