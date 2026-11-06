package io.zz.ecs.member.account.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.member.account.entity.MemberAccountPointRule;
import io.zz.ecs.member.account.service.MemberAccountPointRuleService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.ConfigFieldUtils;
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
 * 会员积分获取规则管理端接口（积分账户下的规则）。
 * 规则参数全部走 config JSON，新增配置项不需要改表结构。
 */
@RestController
@RequestMapping("/member/account/point/rule")
@RequiredArgsConstructor
public class MemberAccountPointRuleController {
    private final MemberAccountPointRuleService memberAccountPointRuleService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> directions = Arrays.stream(MemberAccountPointRule.Direction.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        // types[].ext 带 direction / configClass 与 fields，前端按方向过滤类型、按类型动态渲染配置表单
        List<WebOption> types = Arrays.stream(MemberAccountPointRule.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .ext(Map.of(
                                "direction", e.getDirection().name(),
                                "configClass", e.getConfigClass().getSimpleName(),
                                "fields", ConfigFieldUtils.getConfigFields(e.getConfigClass())))
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("directions", directions, "types", types, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<MemberAccountPointRuleService.MemberAccountPointRuleDTO> page(@RequestBody MemberAccountPointRuleService.PageReq req) {
        return memberAccountPointRuleService.page(req);
    }

    @PostMapping("/list")
    public List<MemberAccountPointRuleService.MemberAccountPointRuleDTO> list(@RequestBody MemberAccountPointRuleService.ListReq req) {
        return memberAccountPointRuleService.list(req);
    }

    @PostMapping("/detail")
    public MemberAccountPointRuleService.MemberAccountPointRuleDTO detail(@RequestBody MemberAccountPointRuleService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return memberAccountPointRuleService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public MemberAccountPointRuleService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return memberAccountPointRuleService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody MemberAccountPointRuleService.StatReq req) {
        return memberAccountPointRuleService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     * config 按 type 传对应结构的 JSON（字段见 web-options 的 types[].ext.fields）；
     * direction 可不传（按 type 补全），传了必须与 type 匹配；
     * 规则编码（code）不接收，由后端自动生成。
     */
    @Data
    static class UpsertReq {
        Long id;
        String name;
        MemberAccountPointRule.Direction direction;
        MemberAccountPointRule.Type type;
        String description;
        Map<String, Object> config;
        EnableEnum status;

        public MemberAccountPointRuleService.UpsertReq toReq(WebOperator operator) {
            return MemberAccountPointRuleService.UpsertReq.builder()
                    .rule(MemberAccountPointRule.builder()
                            .id(id)
                            .name(name)
                            .direction(direction)
                            .type(type)
                            .description(description)
                            .config(config)
                            .status(status)
                            .build())
                    .scene("更新积分规则")
                    .operator(operator)
                    .build();
        }
    }
}
