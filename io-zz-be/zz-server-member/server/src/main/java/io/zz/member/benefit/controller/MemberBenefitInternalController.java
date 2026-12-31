package io.zz.member.benefit.controller;

import io.zz.member.benefit.entity.MemberBenefit;
import io.zz.member.benefit.processor.ShipProcessor;
import io.zz.member.benefit.service.MemberBenefitService;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 权益发放内部服务接口。
 * <p>
 * 供 ECS 订单履约远程调用：操作人固定为系统，不经请求体传入；
 * 发放幂等仍由 member 侧的 {@code sourceNo} 保证，重复调用返回首次权益。
 */
@RestController
@RequestMapping("/benefit/internal")
@RequiredArgsConstructor
public class MemberBenefitInternalController {

    private final MemberBenefitService memberBenefitService;

    @PostMapping("/ship")
    public ShipResp ship(@RequestBody ShipReq req) {
        ShipProcessor.ShipResult result = memberBenefitService.ship(MemberBenefitService.ShipReq.builder()
                .memberId(req.getMemberId())
                .ruleId(req.getRuleId())
                .source(req.getSource())
                .sourceNo(req.getSourceNo())
                .summary(req.getSummary())
                .remark(req.getRemark())
                .operator(WebOperator.SYS)
                .build());
        ShipResp resp = new ShipResp();
        resp.setSuccess(result != null && Boolean.TRUE.equals(result.getSuccess()));
        resp.setBenefitCode(result != null && result.getBenefit() != null
                ? result.getBenefit().getCode() : null);
        resp.setMsg(result == null ? "无发放结果" : result.getMsg());
        return resp;
    }

    @Data
    static class ShipReq {
        Long memberId;
        Long ruleId;
        MemberBenefit.Source source;
        String sourceNo;
        String summary;
        String remark;
    }

    @Data
    static class ShipResp {
        Boolean success;
        String benefitCode;
        String msg;
    }
}
