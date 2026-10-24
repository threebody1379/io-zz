package io.zz.ecs.member.core.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.member.core.entity.MemberAddress;
import io.zz.ecs.member.core.service.MemberAddressService;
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
 * 会员收货地址管理端接口。
 */
@RestController
@RequestMapping("/member/address")
@RequiredArgsConstructor
public class MemberAddressController {
    private final MemberAddressService memberAddressService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(MemberAddress.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses, "features", features);
    }

    @PostMapping("/page")
    public IPage<MemberAddressService.MemberAddressDTO> page(@RequestBody MemberAddressService.PageReq req) {
        return memberAddressService.page(req);
    }

    @PostMapping("/list")
    public List<MemberAddressService.MemberAddressDTO> list(@RequestBody MemberAddressService.ListReq req) {
        return memberAddressService.list(req);
    }

    @PostMapping("/detail")
    public MemberAddressService.MemberAddressDTO detail(@RequestBody MemberAddressService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return memberAddressService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public MemberAddressService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return memberAddressService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody MemberAddressService.StatReq req) {
        return memberAddressService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long memberId;
        String receiverName;
        String receiverPhone;
        String province;
        String provinceCode;
        String city;
        String cityCode;
        String district;
        String districtCode;
        String town;
        String townCode;
        String detail;
        EnableEnum status;
        Set<MemberAddress.Feature> enabledFeatures;
        Set<MemberAddress.Feature> disabledFeatures;

        public MemberAddressService.UpsertReq toReq(WebOperator operator) {
            return MemberAddressService.UpsertReq.builder()
                    .address(MemberAddress.builder()
                            .id(id)
                            .memberId(memberId)
                            .receiverName(receiverName)
                            .receiverPhone(receiverPhone)
                            .province(province)
                            .provinceCode(provinceCode)
                            .city(city)
                            .cityCode(cityCode)
                            .district(district)
                            .districtCode(districtCode)
                            .town(town)
                            .townCode(townCode)
                            .detail(detail)
                            .status(status)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新收货地址")
                    .operator(operator)
                    .build();
        }
    }
}
