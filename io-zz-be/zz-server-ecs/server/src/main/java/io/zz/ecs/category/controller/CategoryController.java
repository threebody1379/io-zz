package io.zz.ecs.category.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.category.entity.Category;
import io.zz.ecs.category.service.CategoryService;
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

/**
 * 商品分类管理端接口。
 */
@RestController
@RequestMapping("/category")
@RequiredArgsConstructor
public class CategoryController {
    private final CategoryService categoryService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(Category.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses, "features", features);
    }

    @PostMapping("/page")
    public IPage<CategoryService.CategoryDTO> page(@RequestBody CategoryService.PageReq req) {
        return categoryService.page(req);
    }

    @PostMapping("/list")
    public List<CategoryService.CategoryDTO> list(@RequestBody CategoryService.ListReq req) {
        return categoryService.list(req);
    }

    @PostMapping("/detail")
    public CategoryService.CategoryDTO detail(@RequestBody CategoryService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return categoryService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public CategoryService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return categoryService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody CategoryService.StatReq req) {
        return categoryService.stat(req);
    }

    @Data
    static class UpsertReq {
        Long id;
        String name;
        Long parentId;
        String idPath;
        Integer sort;
        String icon;
        String status;
        Set<Category.Feature> enabledFeatures;
        Set<Category.Feature> disabledFeatures;

        public CategoryService.UpsertReq toReq(WebOperator operator) {
            return CategoryService.UpsertReq.builder()
                    .category(Category.builder()
                            .id(id)
                            .name(name)
                            .parentId(parentId)
                            .idPath(idPath)
                            .sort(sort)
                            .icon(icon)
                            .status(status)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新商品分类")
                    .operator(operator)
                    .build();
        }
    }
}
