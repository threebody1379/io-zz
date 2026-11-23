package io.zz.mdm.material.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.foundation.entity.Attachment;
import io.zz.mdm.material.entity.Material.MaterialType;
import io.zz.mdm.material.entity.Sku;
import io.zz.mdm.material.entity.Sku.DeliveryType;
import io.zz.mdm.material.entity.SkuAttrValue;
import io.zz.mdm.material.service.SkuService;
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
 * SKU 主档接口；服务内路径 /sku/**，网关前缀 /mdm/**。
 */
@RestController
@RequestMapping("/sku")
@RequiredArgsConstructor
public class SkuController {
    private final SkuService skuService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> materialTypes = Arrays.stream(MaterialType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> deliveryMethods = Arrays.stream(DeliveryType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("statuses", statuses, "materialTypes", materialTypes,
                "deliveryMethods", deliveryMethods);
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
        // 编辑页需要的子项未显式声明时默认装配
        if (req.getNeedAttrValues() == null) {
            req.setNeedAttrValues(true);
        }
        if (req.getNeedAttachments() == null) {
            req.setNeedAttachments(true);
        }
        return skuService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public SkuService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return skuService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Long materialId;
        Long categoryId;
        Long brandId;
        /** 推荐售价（元，静态参考价，非实时成交价） */
        BigDecimal price;
        /** 主图 URL */
        String image;
        String spec;
        String barcode;
        /** 支持的履约方式：不传按物料类型填缺省，传值须为缺省集合的非空子集 */
        List<DeliveryType> deliveryMethods;
        /** 虚拟交付物业务编码：仅虚拟物料的 SKU 可填 */
        String deliverCode;
        String remark;
        EnableEnum status;
        /** 乐观锁版本号：更新必须回传列表/详情拿到的值 */
        Integer version;
        /** 扩展属性取值：null 不修改，空列表清空 */
        List<SkuAttrValue> attrValues;
        /** 附件：null 不修改，空列表清空 */
        List<Attachment> attachments;
        /** 需要显式置空的实体属性名，如 ["categoryId", "spec", "barcode", "remark"] */
        List<String> updateNullFields;

        public SkuService.UpsertReq toReq(WebOperator operator) {
            return SkuService.UpsertReq.builder()
                    .sku(Sku.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .materialId(materialId)
                            .categoryId(categoryId)
                            .brandId(brandId)
                            .price(price)
                            .image(image)
                            .spec(spec)
                            .barcode(barcode)
                            .deliveryMethods(deliveryMethods)
                            .deliverCode(deliverCode)
                            .remark(remark)
                            .status(status)
                            .version(version)
                            .build())
                    .attrValues(attrValues)
                    .attachments(attachments)
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }
}
