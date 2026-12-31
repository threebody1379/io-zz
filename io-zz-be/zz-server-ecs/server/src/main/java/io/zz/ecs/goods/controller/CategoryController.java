package io.zz.ecs.goods.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.goods.entity.Attachment;
import io.zz.ecs.goods.entity.AttrRef;
import io.zz.ecs.goods.entity.Category;
import io.zz.ecs.goods.service.CategoryService;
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
 * 商品分类（树形）管理端接口。
 * <p>
 * /tree 一次性返回全量树（默认按 priority 排序）；/upsert 的上级分类创建后不可修改（同 OrgService），
 * 编辑时仅更新名称 / 图标 / 排序 / 状态 / 属性 / 附件。
 */
@RestController
@RequestMapping("/goods/category")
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
        return Map.of("statuses", statuses);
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

    @PostMapping("/tree")
    public List<CategoryService.CategoryTreeNodeDTO> tree(@RequestBody CategoryService.TreeReq req) {
        return categoryService.tree(req);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody CategoryService.StatReq req) {
        return categoryService.stat(req);
    }

    @PostMapping("/upsert")
    public CategoryService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return categoryService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String icon;
        /** 上级分类ID，不传/为空表示顶级分类 */
        Long parentId;
        /** 显示顺序（升序） */
        Integer priority;
        EnableEnum status;
        /** 属性取值（分类维度，存于 goods_attr_ref；仅传 attrId/attrCode/attrName/attrValue） */
        List<AttrRef> attrs;
        /** 附件（直接归属该分类，存于 goods_attachment） */
        List<Attachment> attachments;

        public CategoryService.UpsertReq toReq(WebOperator operator) {
            return CategoryService.UpsertReq.builder()
                    .category(Category.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .icon(icon)
                            .parentId(parentId)
                            .priority(priority)
                            .status(status)
                            .build())
                    .attrs(attrs)
                    .attachments(attachments)
                    .scene("更新商品分类")
                    .operator(operator)
                    .build();
        }
    }
}
