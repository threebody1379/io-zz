package io.zz.ecs.goods.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.goods.entity.Attr;
import io.zz.ecs.goods.service.AttrService;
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
 * 商品属性（挂分类，供 SPU/SKU 挂载）管理端接口。
 */
@RestController
@RequestMapping("/goods/attr")
@RequiredArgsConstructor
public class AttrController {
    private final AttrService attrService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> types = Arrays.stream(Attr.AttrTypeEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> scopes = Arrays.stream(Attr.AttrScopeEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses, "types", types, "scopes", scopes);
    }

    @PostMapping("/page")
    public IPage<AttrService.AttrDTO> page(@RequestBody AttrService.PageReq req) {
        return attrService.page(req);
    }

    @PostMapping("/list")
    public List<AttrService.AttrDTO> list(@RequestBody AttrService.ListReq req) {
        return attrService.list(req);
    }

    @PostMapping("/detail")
    public AttrService.AttrDTO detail(@RequestBody AttrService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return attrService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody AttrService.StatReq req) {
        return attrService.stat(req);
    }

    @PostMapping("/upsert")
    public AttrService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return attrService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String type;
        List<WebOption> options;
        List<String> scopes;
        Integer priority;
        EnableEnum status;

        public AttrService.UpsertReq toReq(WebOperator operator) {
            return AttrService.UpsertReq.builder()
                    .attr(Attr.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .type(type == null ? null : Attr.AttrTypeEnum.fromCode(type))
                            .options(options)
                            .scopes(scopes == null ? null
                                    : scopes.stream().map(Attr.AttrScopeEnum::fromCode).toList())
                            .priority(priority)
                            .status(status)
                            .build())
                    .scene("更新商品属性")
                    .operator(operator)
                    .build();
        }
    }
}
