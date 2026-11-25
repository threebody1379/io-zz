package io.zz.member.coupon.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.member.coupon.entity.CouponTemplate;
import io.zz.member.coupon.entity.MemberCoupon;
import io.zz.member.coupon.processor.ShipProcessor;
import io.zz.member.coupon.processor.UseProcessor;
import io.zz.member.coupon.service.MemberCouponService;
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
 * 会员优惠券管理端接口：按模板发券、券码核销，并提供券实例的查询与状态维护。
 * 券码 / 名称 / 类型 / 配置等模板快照由后端在发放时固化，前端不传。
 */
@RestController
@RequestMapping("/coupon")
@RequiredArgsConstructor
public class MemberCouponController {
    private final MemberCouponService memberCouponService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> sources = Arrays.stream(MemberCoupon.Source.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(MemberCoupon.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> types = Arrays.stream(CouponTemplate.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("sources", sources, "statuses", statuses, "types", types);
    }

    @PostMapping("/page")
    public IPage<MemberCouponService.MemberCouponDTO> page(@RequestBody MemberCouponService.PageReq req) {
        return memberCouponService.page(req);
    }

    @PostMapping("/list")
    public List<MemberCouponService.MemberCouponDTO> list(@RequestBody MemberCouponService.ListReq req) {
        return memberCouponService.list(req);
    }

    @PostMapping("/detail")
    public MemberCouponService.MemberCouponDTO detail(@RequestBody MemberCouponService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return memberCouponService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public MemberCouponService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return memberCouponService.upsert(req.toReq(operator));
    }

    /**
     * 按模板发放优惠券：发行量 / 每人限领 / 来源单号幂等由服务端校验。
     */
    @PostMapping("/ship")
    public ShipProcessor.ShipResult ship(@RequestBody @Validated ShipBody req, WebOperator operator) {
        return memberCouponService.ship(req.toReq(operator));
    }

    /**
     * 核销券码：{@code code} 即券码，{@code bizNo} 为调用方生成的幂等单号，
     * {@code orderNo} 为关联订单号。操作人由登录上下文注入，不接受请求体传入。
     */
    @PostMapping("/use")
    public UseProcessor.UseResult use(@RequestBody MemberCouponService.UseReq req, WebOperator operator) {
        req.setOperator(operator);
        return memberCouponService.use(req);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody MemberCouponService.StatReq req) {
        return memberCouponService.stat(req);
    }

    /**
     * HTTP 层请求体：新增时传 memberId / templateId 发放券；更新时只允许改状态、失效时间等可变字段。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long memberId;
        Long templateId;
        MemberCoupon.Source source;
        String sourceNo;
        MemberCoupon.Status status;
        LocalDateTime effectiveTime;
        LocalDateTime expireTime;
        LocalDateTime grantTime;
        String summary;
        String remark;
        List<String> updateNullFields;

        public MemberCouponService.UpsertReq toReq(WebOperator operator) {
            boolean isCreate = id == null;
            return MemberCouponService.UpsertReq.builder()
                    .coupon(MemberCoupon.builder()
                            .id(id)
                            .memberId(isCreate ? memberId : null)
                            .templateId(isCreate ? templateId : null)
                            .source(isCreate ? source : null)
                            .sourceNo(isCreate ? sourceNo : null)
                            .effectiveTime(isCreate ? effectiveTime : null)
                            .expireTime(expireTime)
                            .grantTime(isCreate ? grantTime : null)
                            .status(status)
                            .summary(summary)
                            .remark(remark)
                            .build())
                    .updateNullFields(updateNullFields)
                    .scene("更新会员优惠券")
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class ShipBody {
        Long memberId;
        Long templateId;
        MemberCoupon.Source source;
        String sourceNo;
        LocalDateTime grantTime;
        String summary;
        String remark;

        public MemberCouponService.ShipReq toReq(WebOperator operator) {
            return MemberCouponService.ShipReq.builder()
                    .memberId(memberId)
                    .templateId(templateId)
                    .source(source)
                    .sourceNo(sourceNo)
                    .grantTime(grantTime)
                    .summary(summary)
                    .remark(remark)
                    .operator(operator)
                    .build();
        }
    }
}
