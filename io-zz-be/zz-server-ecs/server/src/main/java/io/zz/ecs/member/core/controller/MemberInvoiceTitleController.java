package io.zz.ecs.member.core.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.member.core.entity.MemberInvoiceTitle;
import io.zz.ecs.member.core.service.MemberInvoiceTitleService;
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
 * 会员发票抬头管理端接口。
 */
@RestController
@RequestMapping("/member/invoice/title")
@RequiredArgsConstructor
public class MemberInvoiceTitleController {
    private final MemberInvoiceTitleService memberInvoiceTitleService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> types = Arrays.stream(MemberInvoiceTitle.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(MemberInvoiceTitle.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("types", types, "statuses", statuses, "features", features);
    }

    @PostMapping("/page")
    public IPage<MemberInvoiceTitleService.MemberInvoiceTitleDTO> page(@RequestBody MemberInvoiceTitleService.PageReq req) {
        return memberInvoiceTitleService.page(req);
    }

    @PostMapping("/list")
    public List<MemberInvoiceTitleService.MemberInvoiceTitleDTO> list(@RequestBody MemberInvoiceTitleService.ListReq req) {
        return memberInvoiceTitleService.list(req);
    }

    @PostMapping("/detail")
    public MemberInvoiceTitleService.MemberInvoiceTitleDTO detail(@RequestBody MemberInvoiceTitleService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return memberInvoiceTitleService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public MemberInvoiceTitleService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return memberInvoiceTitleService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody MemberInvoiceTitleService.StatReq req) {
        return memberInvoiceTitleService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     * 单位抬头（COMPANY）必须传 taxNo。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long memberId;
        MemberInvoiceTitle.Type type;
        String title;
        String taxNo;
        EnableEnum status;
        Set<MemberInvoiceTitle.Feature> enabledFeatures;
        Set<MemberInvoiceTitle.Feature> disabledFeatures;

        public MemberInvoiceTitleService.UpsertReq toReq(WebOperator operator) {
            return MemberInvoiceTitleService.UpsertReq.builder()
                    .invoiceTitle(MemberInvoiceTitle.builder()
                            .id(id)
                            .memberId(memberId)
                            .type(type)
                            .title(title)
                            .taxNo(taxNo)
                            .status(status)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新发票抬头")
                    .operator(operator)
                    .build();
        }
    }
}
