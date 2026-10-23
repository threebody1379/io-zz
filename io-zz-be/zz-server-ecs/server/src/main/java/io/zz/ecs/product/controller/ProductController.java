package io.zz.ecs.product.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.product.entity.Product;
import io.zz.ecs.product.entity.ProductItem;
import io.zz.ecs.product.service.ProductService;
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
 * 商品（SPU）管理端接口。
 */
@RestController
@RequestMapping("/product")
@RequiredArgsConstructor
public class ProductController {
    private final ProductService productService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(Product.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses, "features", features);
    }

    @PostMapping("/page")
    public IPage<ProductService.ProductDTO> page(@RequestBody ProductService.PageReq req) {
        return productService.page(req);
    }

    @PostMapping("/list")
    public List<ProductService.ProductDTO> list(@RequestBody ProductService.ListReq req) {
        return productService.list(req);
    }

    @PostMapping("/detail")
    public ProductService.ProductDTO detail(@RequestBody ProductService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return productService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public ProductService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return productService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody ProductService.StatReq req) {
        return productService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String name;
        Long categoryId;
        String code;
        java.math.BigDecimal price;
        String cover;
        String description;
        String status;
        Set<Product.Feature> enabledFeatures;
        Set<Product.Feature> disabledFeatures;
        List<ProductItem> items;

        public ProductService.UpsertReq toReq(WebOperator operator) {
            return ProductService.UpsertReq.builder()
                    .product(Product.builder()
                            .id(id)
                            .name(name)
                            .categoryId(categoryId)
                            .code(code)
                            .price(price)
                            .cover(cover)
                            .description(description)
                            .status(status)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .items(items)
                    .scene("更新商品")
                    .operator(operator)
                    .build();
        }
    }
}
