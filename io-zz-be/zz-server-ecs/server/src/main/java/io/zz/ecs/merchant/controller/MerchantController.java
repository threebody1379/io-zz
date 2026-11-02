package io.zz.ecs.merchant.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.merchant.entity.Merchant;
import io.zz.ecs.merchant.entity.MerchantAttachment;
import io.zz.ecs.merchant.service.MerchantService;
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
 * 商户 / 门店管理端接口。
 */
@RestController
@RequestMapping("/merchant")
@RequiredArgsConstructor
public class MerchantController {
    private final MerchantService merchantService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> types = Arrays.stream(Merchant.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(Merchant.Feature.values())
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
        return Map.of("statuses", statuses, "types", types, "features", features,
                "usageTypes", usageTypes, "fileTypes", fileTypes);
    }

    @PostMapping("/page")
    public IPage<MerchantService.MerchantDTO> page(@RequestBody MerchantService.PageReq req) {
        return merchantService.page(req);
    }

    @PostMapping("/list")
    public List<MerchantService.MerchantDTO> list(@RequestBody MerchantService.ListReq req) {
        return merchantService.list(req);
    }

    @PostMapping("/detail")
    public MerchantService.MerchantDTO detail(@RequestBody MerchantService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedAttachments(true);
        return merchantService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public MerchantService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req,
                                            WebOperator operator) {
        return merchantService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody MerchantService.StatReq req) {
        return merchantService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     * 编码创建后不可变，编辑时忽略传入值；创建时留空由系统生成（雪花 ID）。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Merchant.Type type;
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
        String description;
        Integer priority;
        EnableEnum status;
        Set<Merchant.Feature> enabledFeatures;
        Set<Merchant.Feature> disabledFeatures;
        /**
         * 附件全量覆盖：null 表示不修改，空数组表示清空
         */
        List<MerchantAttachment> attachments;

        public MerchantService.UpsertReq toReq(WebOperator operator) {
            return MerchantService.UpsertReq.builder()
                    .merchant(Merchant.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .type(type)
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
                            .description(description)
                            .priority(priority)
                            .status(status)
                            .build())
                    .attachments(attachments)
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新商户")
                    .operator(operator)
                    .build();
        }
    }
}
