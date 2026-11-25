package io.zz.member.core.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.member.core.entity.Member;
import io.zz.member.core.service.MemberService;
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

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 会员（客户）管理端接口。
 */
@RestController
@RequestMapping("/core")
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
        List<WebOption> sources = Arrays.stream(Member.Source.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("statuses", statuses, "sources", sources);
    }

    @PostMapping("/page")
    public IPage<MemberService.MemberDTO> page(@RequestBody MemberService.PageReq req) {
        return memberService.page(req);
    }

    @PostMapping("/list")
    public List<MemberService.MemberDTO> list(@RequestBody MemberService.ListReq req) {
        return memberService.list(req);
    }

    /**
     * 详情：请求体带 {@code needUser=true} 时回填关联用户信息（iam 侧用户），
     * 前端据此展示登录账号，不直接展示 userId。
     */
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
     * 积分与余额已下沉到会员账户，不在此维护；标签通过 member.tags 全量替换。
     */
    @Data
    static class UpsertReq {
        Long id;
        String nickname;
        String phone;
        Long userId;
        LocalDate birthday;
        /**
         * 会员标签（自由文本，全量替换；null 表示不修改，空列表表示清空）
         */
        List<String> tags;
        Member.Source source;
        String status;
        /** 会员分类ID（member_category.id，可空） */
        Long categoryId;
        /** 需要显式置空的实体属性名（如清空会员分类传 categoryId） */
        List<String> updateNullFields;
        /**
         * 是否创建系统登录用户（仅新增生效）：勾选后按手机号在 iam 侧开通账号并回写 userId
         */
        Boolean createUser;
        /**
         * 创建系统登录用户时必填：账号所属的 iam 应用ID
         */
        Long appId;

        public MemberService.UpsertReq toReq(WebOperator operator) {
            return MemberService.UpsertReq.builder()
                    .member(Member.builder()
                            .id(id)
                            .nickname(nickname)
                            .phone(phone)
                            .userId(userId)
                            .birthday(birthday)
                            // 标签去重后全量替换（null 不修改，空列表清空）
                            .tags(tags == null ? null : tags.stream().distinct().toList())
                            .source(source)
                            .status(status)
                            .categoryId(categoryId)
                            .build())
                    .updateNullFields(updateNullFields)
                    .createUser(createUser)
                    .appId(appId)
                    .scene("更新会员")
                    .operator(operator)
                    .build();
        }
    }
}
