package io.zz.ecs.member.core.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.member.core.entity.MemberLog;
import io.zz.ecs.member.core.service.MemberLogService;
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
 * 会员领域通用日志查询接口（只读）。
 * <p>
 * 日志只追加不修改，写入入口为 {@code MemberLogService#record}（由各业务域写接口内部调用），
 * 故本 Controller 不提供 upsert / 删除。
 */
@RestController
@RequestMapping("/member/log")
@RequiredArgsConstructor
public class MemberLogController {
    private final MemberLogService memberLogService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> refTypes = Arrays.stream(MemberLog.RefType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> actions = Arrays.stream(MemberLog.Action.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("refTypes", refTypes, "actions", actions);
    }

    @PostMapping("/page")
    public IPage<MemberLogService.MemberLogDTO> page(@RequestBody MemberLogService.PageReq req) {
        return memberLogService.page(req);
    }

    @PostMapping("/list")
    public List<MemberLogService.MemberLogDTO> list(@RequestBody MemberLogService.ListReq req) {
        return memberLogService.list(req);
    }

    @PostMapping("/detail")
    public MemberLogService.MemberLogDTO detail(@RequestBody MemberLogService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return memberLogService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }
}
