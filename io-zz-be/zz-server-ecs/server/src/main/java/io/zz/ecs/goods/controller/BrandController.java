package io.zz.ecs.goods.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.goods.entity.Brand;
import io.zz.ecs.goods.service.BrandService;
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
 * 商品品牌管理端接口。
 */
@RestController
@RequestMapping("/goods/brand")
@RequiredArgsConstructor
public class BrandController {
    private final BrandService brandService;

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
    public IPage<BrandService.BrandDTO> page(@RequestBody BrandService.PageReq req) {
        return brandService.page(req);
    }

    @PostMapping("/list")
    public List<BrandService.BrandDTO> list(@RequestBody BrandService.ListReq req) {
        return brandService.list(req);
    }

    @PostMapping("/detail")
    public BrandService.BrandDTO detail(@RequestBody BrandService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return brandService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody BrandService.StatReq req) {
        return brandService.stat(req);
    }

    @PostMapping("/upsert")
    public BrandService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return brandService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String logo;
        String firstLetter;
        String description;
        Integer priority;
        EnableEnum status;

        public BrandService.UpsertReq toReq(WebOperator operator) {
            return BrandService.UpsertReq.builder()
                    .brand(Brand.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .logo(logo)
                            .firstLetter(firstLetter)
                            .description(description)
                            .priority(priority)
                            .status(status)
                            .build())
                    .scene("更新品牌")
                    .operator(operator)
                    .build();
        }
    }
}
