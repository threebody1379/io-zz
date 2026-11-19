package io.zz.mdm.supplier.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.supplier.domain.SupplierCategory;
import io.zz.mdm.supplier.service.SupplierCategoryService;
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
@RequestMapping("/supplier-category")
@RequiredArgsConstructor
public class SupplierCategoryController {
    private final SupplierCategoryService categoryService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<SupplierCategoryService.SupplierCategoryDTO> page(
            @RequestBody SupplierCategoryService.PageReq req) {
        return categoryService.page(req);
    }

    @PostMapping("/list")
    public List<SupplierCategoryService.SupplierCategoryDTO> list(
            @RequestBody SupplierCategoryService.ListReq req) {
        return categoryService.list(req);
    }

    @PostMapping("/tree")
    public List<SupplierCategoryService.SupplierCategoryTreeNodeDTO> tree(
            @RequestBody SupplierCategoryService.TreeReq req) {
        return categoryService.tree(req);
    }

    @PostMapping("/detail")
    public SupplierCategoryService.SupplierCategoryDTO detail(
            @RequestBody SupplierCategoryService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return categoryService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public SupplierCategoryService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req,
                                                    WebOperator operator) {
        return categoryService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Long parentId;
        Integer priority;
        EnableEnum status;
        /** 需要显式置空的实体属性名（分类无可置空业务列，传值会直接报错） */
        List<String> updateNullFields;

        public SupplierCategoryService.UpsertReq toReq(WebOperator operator) {
            return SupplierCategoryService.UpsertReq.builder()
                    .category(SupplierCategory.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .parentId(parentId)
                            .priority(priority)
                            .status(status)
                            .build())
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }
}
