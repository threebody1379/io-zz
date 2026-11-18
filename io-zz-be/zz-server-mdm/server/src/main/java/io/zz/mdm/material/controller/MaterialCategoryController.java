package io.zz.mdm.material.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.material.entity.MaterialCategory;
import io.zz.mdm.material.entity.MaterialCategoryAttr;
import io.zz.mdm.material.service.MaterialCategoryService;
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
@RequestMapping("/material-category")
@RequiredArgsConstructor
public class MaterialCategoryController {
    private final MaterialCategoryService categoryService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<MaterialCategoryService.MaterialCategoryDTO> page(
            @RequestBody MaterialCategoryService.PageReq req) {
        return categoryService.page(req);
    }

    @PostMapping("/list")
    public List<MaterialCategoryService.MaterialCategoryDTO> list(
            @RequestBody MaterialCategoryService.ListReq req) {
        return categoryService.list(req);
    }

    @PostMapping("/tree")
    public List<MaterialCategoryService.MaterialCategoryTreeNodeDTO> tree(
            @RequestBody MaterialCategoryService.TreeReq req) {
        return categoryService.tree(req);
    }

    @PostMapping("/detail")
    public MaterialCategoryService.MaterialCategoryDTO detail(
            @RequestBody MaterialCategoryService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        // 分类绑定属性是编辑必需项，未显式声明时默认装配
        if (req.getNeedAttrs() == null) {
            req.setNeedAttrs(true);
        }
        return categoryService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public MaterialCategoryService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req,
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
        /** 分类下绑定的属性，传 null 不修改，传空列表清空 */
        List<MaterialCategoryAttr> attrs;
        /** 需要显式置空的实体属性名（分类无可置空业务列，传值会直接报错） */
        List<String> updateNullFields;

        public MaterialCategoryService.UpsertReq toReq(WebOperator operator) {
            return MaterialCategoryService.UpsertReq.builder()
                    .category(MaterialCategory.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .parentId(parentId)
                            .priority(priority)
                            .status(status)
                            .build())
                    .attrs(attrs)
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }
}
