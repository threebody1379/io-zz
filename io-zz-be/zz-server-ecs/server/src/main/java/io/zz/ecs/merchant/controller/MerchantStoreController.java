package io.zz.ecs.merchant.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.merchant.entity.MerchantAttachment;
import io.zz.ecs.merchant.entity.MerchantStore;
import io.zz.ecs.merchant.service.MerchantStoreService;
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
import java.util.Set;

/**
 * 门店档案管理端接口（商户主体见 {@code /merchant}）。
 */
@RestController
@RequestMapping("/store")
@RequiredArgsConstructor
public class MerchantStoreController {
    private final MerchantStoreService merchantStoreService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(MerchantStore.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> usageTypes = Arrays.stream(MerchantAttachment.UsageType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> fileTypes = Arrays.stream(MerchantAttachment.FileType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> refTypes = Arrays.stream(MerchantAttachment.RefType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses, "features", features,
                "usageTypes", usageTypes, "fileTypes", fileTypes, "refTypes", refTypes);
    }

    @PostMapping("/page")
    public IPage<MerchantStoreService.MerchantStoreDTO> page(@RequestBody MerchantStoreService.PageReq req) {
        return merchantStoreService.page(req);
    }

    @PostMapping("/list")
    public List<MerchantStoreService.MerchantStoreDTO> list(@RequestBody MerchantStoreService.ListReq req) {
        return merchantStoreService.list(req);
    }

    @PostMapping("/detail")
    public MerchantStoreService.MerchantStoreDTO detail(@RequestBody MerchantStoreService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedAttachments(true);
        req.setNeedMerchant(true);
        return merchantStoreService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public MerchantStoreService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req,
                                         WebOperator operator) {
        return merchantStoreService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody MerchantStoreService.StatReq req) {
        return merchantStoreService.stat(req);
    }

    /**
     * HTTP 层请求体：门店编码即线下支付渠道门店号，创建后不可变；
     * 归属商户（merchantId）创建后同样不可变。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long merchantId;
        String code;
        String name;
        String logo;
        String contactName;
        String phone;
        String businessHours;
        String province;
        String provinceCode;
        String city;
        String cityCode;
        String district;
        String districtCode;
        String town;
        String townCode;
        String detail;
        BigDecimal longitude;
        BigDecimal latitude;
        String poiId;
        String poiName;
        String description;
        Integer priority;
        EnableEnum status;
        Set<MerchantStore.Feature> enabledFeatures;
        Set<MerchantStore.Feature> disabledFeatures;
        /**
         * 门店附件全量覆盖：null 表示不修改，空数组表示清空
         */
        List<MerchantAttachment> attachments;

        public MerchantStoreService.UpsertReq toReq(WebOperator operator) {
            return MerchantStoreService.UpsertReq.builder()
                    .store(MerchantStore.builder()
                            .id(id)
                            .merchantId(merchantId)
                            .code(code)
                            .name(name)
                            .logo(logo)
                            .contactName(contactName)
                            .phone(phone)
                            .businessHours(businessHours)
                            .province(province)
                            .provinceCode(provinceCode)
                            .city(city)
                            .cityCode(cityCode)
                            .district(district)
                            .districtCode(districtCode)
                            .town(town)
                            .townCode(townCode)
                            .detail(detail)
                            .longitude(longitude)
                            .latitude(latitude)
                            .poiId(poiId)
                            .poiName(poiName)
                            .description(description)
                            .priority(priority)
                            .status(status)
                            .build())
                    .attachments(attachments)
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新门店")
                    .operator(operator)
                    .build();
        }
    }
}
