package io.zz.mdm.material.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.foundation.entity.Attachment;
import io.zz.mdm.material.entity.Material;
import io.zz.mdm.material.entity.Material.MaterialType;
import io.zz.mdm.material.entity.MaterialAttrValue;
import io.zz.mdm.material.entity.MaterialBarcode;
import io.zz.mdm.material.entity.MaterialBarcode.BarcodeTypeEnum;
import io.zz.mdm.material.entity.MaterialUnitConversion;
import io.zz.mdm.material.service.MaterialService;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 物料主档接口；服务内路径 /material/**，网关前缀 /mdm/**。
 */
@RestController
@RequestMapping("/material")
@RequiredArgsConstructor
public class MaterialController {
    private final MaterialService materialService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> materialTypes = Arrays.stream(MaterialType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> barcodeTypes = Arrays.stream(BarcodeTypeEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> hazardLevels = Arrays.stream(Material.HazardLevel.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("materialTypes", materialTypes, "statuses", statuses,
                "barcodeTypes", barcodeTypes, "hazardLevels", hazardLevels);
    }

    @PostMapping("/page")
    public IPage<MaterialService.MaterialDTO> page(@RequestBody MaterialService.PageReq req) {
        return materialService.page(req);
    }

    @PostMapping("/list")
    public List<MaterialService.MaterialDTO> list(@RequestBody MaterialService.ListReq req) {
        return materialService.list(req);
    }

    @PostMapping("/detail")
    public MaterialService.MaterialDTO detail(@RequestBody MaterialService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        // 编辑页需要的子项未显式声明时默认装配（日志仍按需，由 needLogs 控制）
        if (req.getNeedBarcodes() == null && req.getNeedPrimaryBarcode() == null) {
            req.setNeedBarcodes(true);
        }
        if (req.getNeedAttrValues() == null) {
            req.setNeedAttrValues(true);
        }
        if (req.getNeedUnitConversions() == null) {
            req.setNeedUnitConversions(true);
        }
        if (req.getNeedAttachments() == null) {
            req.setNeedAttachments(true);
        }
        return materialService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    /** 扫码解析：条码 → 物料 + 单位 + 折算系数 + 基础单位数量，下游扫码不再自己拼两次查询 */
    @PostMapping("/resolve-barcode")
    public MaterialService.ResolveBarcodeDTO resolveBarcode(@RequestBody MaterialService.ResolveBarcodeReq req) {
        return materialService.resolveBarcode(req);
    }

    @PostMapping("/upsert")
    public MaterialService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return materialService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String spec;
        String source;
        Material.HazardLevel hazardLevel;
        BigDecimal length;
        BigDecimal width;
        BigDecimal height;
        BigDecimal volume;
        BigDecimal weight;
        MaterialType materialType;
        Long categoryId;
        Long brandId;
        String baseUnitCode;
        Integer shelfLifeDays;
        Boolean batchManaged;
        Boolean expiryManaged;
        EnableEnum status;
        /** 乐观锁版本号：更新必须回传列表/详情拿到的值 */
        Integer version;
        /** 条码：null 不修改，空列表清空 */
        List<MaterialBarcode> barcodes;
        /** 扩展属性取值：null 不修改，空列表清空 */
        List<MaterialAttrValue> attrValues;
        /** 单位换算行：null 不修改，空列表清空 */
        List<MaterialUnitConversion> unitConversions;
        /** 附件：null 不修改，空列表清空 */
        List<Attachment> attachments;
        /** 需要显式置空的实体属性名，如 ["categoryId", "shelfLifeDays"] */
        List<String> updateNullFields;

        public MaterialService.UpsertReq toReq(WebOperator operator) {
            // batchManaged / expiryManaged 落库为 feature 位，这里转换成「开启 / 关闭」两个集合
            Set<Material.Feature> enableFeatures = new HashSet<>();
            Set<Material.Feature> disableFeatures = new HashSet<>();
            if (batchManaged != null) {
                (batchManaged ? enableFeatures : disableFeatures).add(Material.Feature.BATCH_MANAGED);
            }
            if (expiryManaged != null) {
                (expiryManaged ? enableFeatures : disableFeatures).add(Material.Feature.EXPIRY_MANAGED);
            }
            return MaterialService.UpsertReq.builder()
                    .material(Material.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .spec(spec)
                            .source(source)
                            .hazardLevel(hazardLevel)
                            .length(length)
                            .width(width)
                            .height(height)
                            .volume(volume)
                            .weight(weight)
                            .materialType(materialType)
                            .categoryId(categoryId)
                            .brandId(brandId)
                            .baseUnitCode(baseUnitCode)
                            .shelfLifeDays(shelfLifeDays)
                            .status(status)
                            .version(version)
                            .build())
                    .enableFeatures(enableFeatures)
                    .disableFeatures(disableFeatures)
                    .barcodes(barcodes)
                    .attrValues(attrValues)
                    .unitConversions(unitConversions)
                    .attachments(attachments)
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }
}
