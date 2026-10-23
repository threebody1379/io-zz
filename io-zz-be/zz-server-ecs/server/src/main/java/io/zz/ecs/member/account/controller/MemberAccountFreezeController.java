package io.zz.ecs.member.account.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.member.account.entity.MemberAccountFreeze;
import io.zz.ecs.member.account.service.MemberAccountFreezeService;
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
 * 会员账户冻结记录查询接口（只读，冻结/取消/扣减走 /member/account/process）。
 */
@RestController
@RequestMapping("/member/account/freeze")
@RequiredArgsConstructor
public class MemberAccountFreezeController {
    private final MemberAccountFreezeService memberAccountFreezeService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(MemberAccountFreeze.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<MemberAccountFreezeService.MemberAccountFreezeDTO> page(@RequestBody MemberAccountFreezeService.PageReq req) {
        return memberAccountFreezeService.page(req);
    }

    @PostMapping("/list")
    public List<MemberAccountFreezeService.MemberAccountFreezeDTO> list(@RequestBody MemberAccountFreezeService.ListReq req) {
        return memberAccountFreezeService.list(req);
    }

    @PostMapping("/detail")
    public MemberAccountFreezeService.MemberAccountFreezeDTO detail(@RequestBody MemberAccountFreezeService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return memberAccountFreezeService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody MemberAccountFreezeService.StatReq req) {
        return memberAccountFreezeService.stat(req);
    }
}
