package io.zz.ecs.member.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.member.entity.Member;
import io.zz.ecs.member.service.MemberService;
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
 * 会员（客户）管理端接口。
 */
@RestController
@RequestMapping("/member")
@RequiredArgsConstructor
public class MemberController {
    private final MemberService memberService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> features = Arrays.stream(Member.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses, "features", features);
    }

    @PostMapping("/page")
    public IPage<MemberService.MemberDTO> page(@RequestBody MemberService.PageReq req) {
        return memberService.page(req);
    }

    @PostMapping("/list")
    public List<MemberService.MemberDTO> list(@RequestBody MemberService.ListReq req) {
        return memberService.list(req);
    }

    @PostMapping("/detail")
    public MemberService.MemberDTO detail(@RequestBody MemberService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return memberService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public MemberService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return memberService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody MemberService.StatReq req) {
        return memberService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String nickname;
        String phone;
        Integer level;
        Integer points;
        BigDecimal balance;
        String status;
        Set<Member.Feature> enabledFeatures;
        Set<Member.Feature> disabledFeatures;

        public MemberService.UpsertReq toReq(WebOperator operator) {
            return MemberService.UpsertReq.builder()
                    .member(Member.builder()
                            .id(id)
                            .nickname(nickname)
                            .phone(phone)
                            .level(level)
                            .points(points)
                            .balance(balance)
                            .status(status)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新会员")
                    .operator(operator)
                    .build();
        }
    }
}
