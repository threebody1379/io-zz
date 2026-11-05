package io.zz.ecs.goods.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.goods.entity.Attachment;
import io.zz.ecs.goods.entity.Sku;
import io.zz.ecs.goods.service.SkuService;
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
 * 商品 SKU（库存量单位）管理端接口。
 */
@RestController
@RequestMapping("/goods/sku")
@RequiredArgsConstructor
public class SkuController {
    private final SkuService skuService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> types = Arrays.stream(Sku.ProductType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        // 商品类型可用履约方式随字典下发，前端无需再维护一份映射
                        .ext(Map.of("availableDeliveryTypes", e.getAvailableDeliveryTypes().stream()
                                .map(Enum::name).toList()))
                        .build())
                .toList();
        List<WebOption> deliveryTypes = Arrays.stream(Sku.DeliveryType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        // 只下发静态字典：可选的权益规则由页面直接查 /member/benefit/rule/list，
        // 不放进 web-options，避免前端缓存字典后新增/变更规则不刷新。
        return Map.of("statuses", statuses, "types", types, "deliveryTypes", deliveryTypes);
    }

    @PostMapping("/page")
    public IPage<SkuService.SkuDTO> page(@RequestBody SkuService.PageReq req) {
        return skuService.page(req);
    }

    @PostMapping("/list")
    public List<SkuService.SkuDTO> list(@RequestBody SkuService.ListReq req) {
        return skuService.list(req);
    }

    @PostMapping("/detail")
    public SkuService.SkuDTO detail(@RequestBody SkuService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return skuService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody SkuService.StatReq req) {
        return skuService.stat(req);
    }

    @PostMapping("/upsert")
    public SkuService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return skuService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Long spuId;
        String image;
        BigDecimal price;
        BigDecimal marketPrice;
        Integer priority;
        EnableEnum status;
        /** 商品类型：PHYSICAL 实物 / BENEFIT 权益商品（null 表示编辑时不修改） */
        Sku.ProductType type;
        /** 交付物编码；仅 BENEFIT 等虚拟交付类型必填，其它类型由后端强制清空 */
        String deliverCode;
        /** 支持的履约方式；空数组表示不声明（按商品类型缺省），null 表示编辑时不修改 */
        List<Sku.DeliveryType> deliveryMethods;
        /** 销售属性取值（SKU 维度，存于 goods_attr_ref） */
        List<SkuService.SkuAttrValueReq> attrs;
        /** 附件（直接归属该 SKU，存于 goods_attachment） */
        List<Attachment> attachments;

        public SkuService.UpsertReq toReq(WebOperator operator) {
            return SkuService.UpsertReq.builder()
                    .sku(Sku.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .spuId(spuId)
                            .image(image)
                            .price(price)
                            .marketPrice(marketPrice)
                            .priority(priority)
                            .status(status)
                            // 显式设置 type：null 交由 updateById 忽略，避免把已有权益商品重置为实物
                            .type(type)
                            .deliverCode(deliverCode)
                            .deliveryMethods(deliveryMethods)
                            .build())
                    .attrs(attrs)
                    .attachments(attachments)
                    .scene("更新SKU")
                    .operator(operator)
                    .build();
        }
    }
}
