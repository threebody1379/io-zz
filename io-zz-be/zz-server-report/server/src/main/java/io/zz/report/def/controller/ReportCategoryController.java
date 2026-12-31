package io.zz.report.def.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.report.def.entity.ReportCategory;
import io.zz.report.def.service.ReportCategoryService;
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
 * 报表分类（树形，运行时动态维护）接口；服务内路径 /category/**，网关前缀 /report/**。
 * <p>
 * 分类为租户内树形基础数据：/tree 一次性返回全量树（默认按 priority 排序）；
 * /upsert 编辑时支持变更上级分类，后端负责防环与子树 idPath 级联刷新。
 */
@RestController
@RequestMapping("/category")
@RequiredArgsConstructor
public class ReportCategoryController {

    private final ReportCategoryService reportCategoryService;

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
    public IPage<ReportCategoryService.ReportCategoryDTO> page(
            @RequestBody ReportCategoryService.PageReq req) {
        return reportCategoryService.page(req);
    }

    @PostMapping("/list")
    public List<ReportCategoryService.ReportCategoryDTO> list(
            @RequestBody ReportCategoryService.ListReq req) {
        return reportCategoryService.list(req);
    }

    @PostMapping("/detail")
    public ReportCategoryService.ReportCategoryDTO detail(
            @RequestBody ReportCategoryService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return reportCategoryService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/tree")
    public List<ReportCategoryService.ReportCategoryTreeNodeDTO> tree(
            @RequestBody ReportCategoryService.TreeReq req) {
        return reportCategoryService.tree(req);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody ReportCategoryService.StatReq req) {
        return reportCategoryService.stat(req);
    }

    @PostMapping("/upsert")
    public ReportCategoryService.UpsertDTO upsert(
            @RequestBody @Validated UpsertReq req, WebOperator operator) {
        return reportCategoryService.upsert(req.toReq(operator));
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

        public ReportCategoryService.UpsertReq toReq(WebOperator operator) {
            return ReportCategoryService.UpsertReq.builder()
                    .category(ReportCategory.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .parentId(parentId)
                            .priority(priority)
                            .status(status)
                            .build())
                    .scene("更新报表分类")
                    .operator(operator)
                    .build();
        }
    }
}
