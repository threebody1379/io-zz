package io.zz.ecs.member.account.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.member.account.entity.MemberAccountTrans;
import io.zz.ecs.member.account.service.MemberAccountTransService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOption;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 会员账户流水查询接口（只读，流水只追加不修改）。
 */
@RestController
@RequestMapping("/member/account/trans")
@RequiredArgsConstructor
public class MemberAccountTransController {
    private final MemberAccountTransService memberAccountTransService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> directions = Arrays.stream(MemberAccountTrans.Direction.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("directions", directions);
    }

    @PostMapping("/page")
    public IPage<MemberAccountTransService.MemberAccountTransDTO> page(@RequestBody MemberAccountTransService.PageReq req) {
        return memberAccountTransService.page(req);
    }

    @PostMapping("/list")
    public List<MemberAccountTransService.MemberAccountTransDTO> list(@RequestBody MemberAccountTransService.ListReq req) {
        return memberAccountTransService.list(req);
    }

    @PostMapping("/detail")
    public MemberAccountTransService.MemberAccountTransDTO detail(@RequestBody MemberAccountTransService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return memberAccountTransService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody MemberAccountTransService.StatReq req) {
        return memberAccountTransService.stat(req);
    }
}
