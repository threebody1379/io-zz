package io.zz.member.category.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.member.category.entity.MemberCategory;
import io.zz.member.category.service.MemberCategoryService;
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

/** 会员分类管理端接口：网关路径 /member/category/**。 */
@RestController
@RequestMapping("/category")
@RequiredArgsConstructor
public class MemberCategoryController {

    private final MemberCategoryService memberCategoryService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<MemberCategoryService.MemberCategoryDTO> page(@RequestBody MemberCategoryService.PageReq req) {
        return memberCategoryService.page(req);
    }

    @PostMapping("/list")
    public List<MemberCategoryService.MemberCategoryDTO> list(@RequestBody MemberCategoryService.ListReq req) {
        return memberCategoryService.list(req);
    }

    @PostMapping("/tree")
    public List<MemberCategoryService.MemberCategoryTreeNodeDTO> tree(@RequestBody MemberCategoryService.TreeReq req) {
        return memberCategoryService.tree(req);
    }

    @PostMapping("/detail")
    public MemberCategoryService.MemberCategoryDTO detail(@RequestBody MemberCategoryService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return memberCategoryService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public MemberCategoryService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req,
                                                  WebOperator operator) {
        return memberCategoryService.upsert(req.toReq(operator));
    }

    /** HTTP 层请求体：只含业务字段 + 可选 id，审计/操作人由框架注入。 */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Long parentId;
        Integer priority;
        EnableEnum status;
        /** 分类无可置空业务列，传值会直接报错 */
        List<String> updateNullFields;

        public MemberCategoryService.UpsertReq toReq(WebOperator operator) {
            return MemberCategoryService.UpsertReq.builder()
                    .category(MemberCategory.builder()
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
