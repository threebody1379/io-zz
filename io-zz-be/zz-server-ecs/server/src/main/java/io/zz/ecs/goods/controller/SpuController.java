package io.zz.ecs.goods.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.goods.entity.Attachment;
import io.zz.ecs.goods.entity.AttrRef;
import io.zz.ecs.goods.entity.Spu;
import io.zz.ecs.goods.entity.SpuSku;
import io.zz.ecs.goods.service.SpuService;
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

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 商品 SPU 管理端接口：销售 SKU 绑定随 SPU 一起维护，不单独提供写入口。
 */
@RestController
@RequestMapping("/goods/spu")
@RequiredArgsConstructor
public class SpuController {
    private final SpuService spuService;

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
    public IPage<SpuService.SpuDTO> page(@RequestBody SpuService.PageReq req) {
        return spuService.page(req);
    }

    @PostMapping("/list")
    public List<SpuService.SpuDTO> list(@RequestBody SpuService.ListReq req) {
        return spuService.list(req);
    }

    @PostMapping("/detail")
    public SpuService.SpuDTO detail(@RequestBody SpuService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return spuService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody SpuService.StatReq req) {
        return spuService.stat(req);
    }

    @PostMapping("/upsert")
    public SpuService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return spuService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Long categoryId;
        /** MDM 品牌 ID（md_brand.id） */
        Long brandId;
        String image;
        String description;
        /** 图文详情（富文本 HTML） */
        String detail;
        Integer priority;
        EnableEnum status;
        /** 属性取值（SPU 维度，存于 goods_attr_ref） */
        List<AttrRef> attrs;
        /** 附件（直接归属该 SPU，存于 goods_attachment） */
        List<Attachment> attachments;
        /** 销售 SKU 绑定：不传不修改，空数组清空 */
        List<SpuSkuUpsert> skus;

        public SpuService.UpsertReq toReq(WebOperator operator) {
            return SpuService.UpsertReq.builder()
                    .spu(Spu.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .categoryId(categoryId)
                            .brandId(brandId)
                            .image(image)
                            .description(description)
                            .detail(detail)
                            .priority(priority)
                            .status(status)
                            .build())
                    .attrs(attrs)
                    .attachments(attachments)
                    .skus(skus == null ? null : skus.stream().map(SpuSkuUpsert::toReq).toList())
                    .scene("更新SPU")
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class SpuSkuUpsert {
        Long id;
        /** MDM SKU ID（md_sku.id） */
        Long mdSkuId;
        BigDecimal price;
        BigDecimal marketPrice;
        Integer priority;
        EnableEnum status;
        SpuSku.ProductType type;
        List<SpuSku.DeliveryType> deliveryMethods;
        String deliverCode;
        /** 销售属性取值（SPU_SKU 维度） */
        List<SpuService.SpuSkuAttrValueReq> attrs;
        /** 附件（直接归属该销售 SKU） */
        List<Attachment> attachments;

        SpuService.SpuSkuUpsert toReq() {
            return SpuService.SpuSkuUpsert.builder()
                    .id(id)
                    .mdSkuId(mdSkuId)
                    .price(price)
                    .marketPrice(marketPrice)
                    .priority(priority)
                    .status(status)
                    .type(type)
                    .deliveryMethods(deliveryMethods)
                    .deliverCode(deliverCode)
                    .attrs(attrs)
                    .attachments(attachments)
                    .build();
        }
    }
}
