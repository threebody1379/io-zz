package io.zz.ecs.member.benefit.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.member.benefit.entity.MemberBenefit;
import io.zz.ecs.member.benefit.entity.MemberBenefitRule;
import io.zz.ecs.member.benefit.processor.UseProcessor;
import io.zz.ecs.member.benefit.service.MemberBenefitService;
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

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 会员权益管理端接口：按权益规则把权益发放给会员，维护权益状态与使用次数，并提供凭证核销入口。
 * 名称 / 类型 / 配置 / 编码均由后端在发放时按规则固化，前端不传。
 */
@RestController
@RequestMapping("/member/benefit")
@RequiredArgsConstructor
public class MemberBenefitController {
    private final MemberBenefitService memberBenefitService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> sources = Arrays.stream(MemberBenefit.Source.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(MemberBenefit.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> types = Arrays.stream(MemberBenefitRule.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("sources", sources, "statuses", statuses, "types", types);
    }

    @PostMapping("/page")
    public IPage<MemberBenefitService.MemberBenefitDTO> page(@RequestBody MemberBenefitService.PageReq req) {
        return memberBenefitService.page(req);
    }

    @PostMapping("/list")
    public List<MemberBenefitService.MemberBenefitDTO> list(@RequestBody MemberBenefitService.ListReq req) {
        return memberBenefitService.list(req);
    }

    @PostMapping("/detail")
    public MemberBenefitService.MemberBenefitDTO detail(@RequestBody MemberBenefitService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return memberBenefitService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public MemberBenefitService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return memberBenefitService.upsert(req.toReq(operator));
    }

    /**
     * 核销权益凭证：{@code code} 即权益实例编码（核销码），{@code bizNo} 为调用方生成的幂等单号。
     * 操作人由登录上下文注入，不接受请求体传入；核销不回写订单履约状态。
     */
    @PostMapping("/use")
    public UseProcessor.UseResult use(@RequestBody MemberBenefitService.UseReq req, WebOperator operator) {
        req.setOperator(operator);
        return memberBenefitService.use(req);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody MemberBenefitService.StatReq req) {
        return memberBenefitService.stat(req);
    }

    /**
     * HTTP 层请求体：新增时传 memberId / ruleId 发放权益；更新时只允许改状态、次数、失效时间等可变字段，
     * 发放时固化的字段在 toReq() 中直接置空，Service 层再做一次防守校验。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long memberId;
        Long ruleId;
        MemberBenefit.Source source;
        String sourceNo;
        MemberBenefit.Status status;
        Integer totalCount;
        Integer usedCount;
        LocalDateTime effectiveTime;
        LocalDateTime expireTime;
        LocalDateTime grantTime;
        String summary;
        String remark;
        List<String> updateNullFields;

        public MemberBenefitService.UpsertReq toReq(WebOperator operator) {
            boolean isCreate = id == null;
            return MemberBenefitService.UpsertReq.builder()
                    .benefit(MemberBenefit.builder()
                            .id(id)
                            .memberId(isCreate ? memberId : null)
                            .ruleId(isCreate ? ruleId : null)
                            .source(isCreate ? source : null)
                            .sourceNo(isCreate ? sourceNo : null)
                            .totalCount(totalCount)
                            .usedCount(usedCount)
                            .effectiveTime(isCreate ? effectiveTime : null)
                            .expireTime(expireTime)
                            .grantTime(isCreate ? grantTime : null)
                            .status(status)
                            .summary(summary)
                            .remark(remark)
                            .build())
                    .updateNullFields(updateNullFields)
                    .scene("更新会员权益")
                    .operator(operator)
                    .build();
        }
    }
}
