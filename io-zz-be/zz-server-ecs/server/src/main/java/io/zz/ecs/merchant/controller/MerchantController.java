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

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 商户主体管理端接口（门店档案见 {@code /store}）。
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
        return Map.of("statuses", statuses, "types", types,
                "usageTypes", usageTypes, "fileTypes", fileTypes, "refTypes", refTypes);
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
     * HTTP 层请求体：只承载商户主体字段，门店属性由 {@code /store/upsert} 维护。
     * 编码创建后不可变，编辑时忽略传入值；创建时留空由系统生成（雪花 ID）。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Merchant.Type type;
        String contactName;
        String phone;
        String description;
        Integer priority;
        EnableEnum status;
        /**
         * 商户级附件（证照）全量覆盖：null 表示不修改，空数组表示清空
         */
        List<MerchantAttachment> attachments;

        public MerchantService.UpsertReq toReq(WebOperator operator) {
            return MerchantService.UpsertReq.builder()
                    .merchant(Merchant.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .type(type)
                            .contactName(contactName)
                            .phone(phone)
                            .description(description)
                            .priority(priority)
                            .status(status)
                            .build())
                    .attachments(attachments)
                    .scene("更新商户")
                    .operator(operator)
                    .build();
        }
    }
}
