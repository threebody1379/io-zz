package io.zz.ecs.member.account.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.ecs.member.account.entity.MemberAccount;
import io.zz.ecs.member.account.processor.MemberAccountProcessor;
import io.zz.ecs.member.account.service.MemberAccountService;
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
import java.util.Optional;

/**
 * 会员账户管理端接口（积分账户 / 余额账户）。
 */
@RestController
@RequestMapping("/member/account")
@RequiredArgsConstructor
public class MemberAccountController {
    private final MemberAccountService memberAccountService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        // 类型选项带单位（BALANCE-元 / POINTS-个），前端金额展示直接用
        List<WebOption> types = Arrays.stream(MemberAccount.Type.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .ext(Map.of("unit", e.getUnit()))
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> actions = Arrays.stream(MemberAccountProcessor.Action.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("types", types, "statuses", statuses, "actions", actions);
    }

    @PostMapping("/page")
    public IPage<MemberAccountService.MemberAccountDTO> page(@RequestBody MemberAccountService.PageReq req) {
        return memberAccountService.page(req);
    }

    @PostMapping("/list")
    public List<MemberAccountService.MemberAccountDTO> list(@RequestBody MemberAccountService.ListReq req) {
        return memberAccountService.list(req);
    }

    @PostMapping("/detail")
    public MemberAccountService.MemberAccountDTO detail(@RequestBody MemberAccountService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return memberAccountService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public MemberAccountService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return memberAccountService.upsert(req.toReq(operator));
    }

    /**
     * 账户交易：增加 / 冻结 / 取消冻结 / 扣减。
     * 金额只能通过本接口变更，upsert 不允许直接改金额。
     */
    @PostMapping("/process")
    public MemberAccountProcessor.ProcessResult process(@RequestBody @Validated ProcessReq req, WebOperator operator) {
        return memberAccountService.process(req.toReq(operator));
    }

    /**
     * 批量账户交易：一次请求可同时处理积分账户与余额账户（按账户ID或会员+账户类型定位），
     * 交易动作与业务信息整单共用，子交易按顺序执行，整体一个事务，任一失败整体回滚。
     */
    @PostMapping("/process-batch")
    public List<MemberAccountProcessor.ProcessResult> processBatch(@RequestBody @Validated BatchProcessReq req, WebOperator operator) {
        return memberAccountService.processBatch(req.toReqs(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody MemberAccountService.StatReq req) {
        return memberAccountService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        Long memberId;
        MemberAccount.Type type;
        String name;
        EnableEnum status;

        public MemberAccountService.UpsertReq toReq(WebOperator operator) {
            return MemberAccountService.UpsertReq.builder()
                    .account(MemberAccount.builder()
                            .id(id)
                            .memberId(memberId)
                            .type(type)
                            .name(name)
                            .status(status)
                            .build())
                    .scene("更新会员账户")
                    .operator(operator)
                    .build();
        }
    }

    /**
     * HTTP 层批量交易请求体：交易动作与业务信息（bizType/bizNo/summary/remark）整单共用，
     * 每个子项只描述目标账户与金额，典型场景：同一业务单同时扣减积分账户与余额账户。
     */
    @Data
    static class BatchProcessReq {
        /** 交易动作（整批共用） */
        MemberAccountProcessor.Action action;
        /** 业务类型（整批共用） */
        String bizType;
        /** 业务单号（幂等校验用，整批共用） */
        String bizNo;
        String summary;
        String remark;

        /** 子交易列表：按顺序执行，任一失败整体回滚 */
        List<Item> items;

        public List<MemberAccountService.ProcessReq> toReqs(WebOperator operator) {
            return Optional.ofNullable(items).orElseGet(List::of).stream()
                    .map(e -> MemberAccountService.ProcessReq.builder()
                            .accountId(e.accountId)
                            .memberId(e.memberId)
                            .accountType(e.accountType)
                            .action(action)
                            .bizType(bizType)
                            .bizNo(bizNo)
                            .amount(e.amount)
                            .summary(summary)
                            .remark(remark)
                            .operator(operator)
                            .build())
                    .toList();
        }

        /**
         * 批量子项：只描述账户与金额。
         */
        @Data
        static class Item {
            /** 账户ID（与 memberId + accountType 二选一，accountId 优先） */
            Long accountId;
            /** 会员ID（accountId 为空时必填） */
            Long memberId;
            /** 账户类型（accountId 为空时必填） */
            MemberAccount.Type accountType;
            /** 交易金额（恒为正数） */
            BigDecimal amount;
        }
    }

    /**
     * HTTP 层交易请求体。
     */
    @Data
    static class ProcessReq {
        Long accountId;
        Long memberId;
        MemberAccount.Type accountType;
        MemberAccountProcessor.Action action;
        String bizType;
        String bizNo;
        BigDecimal amount;
        String summary;
        String remark;

        public MemberAccountService.ProcessReq toReq(WebOperator operator) {
            return MemberAccountService.ProcessReq.builder()
                    .accountId(accountId)
                    .memberId(memberId)
                    .accountType(accountType)
                    .action(action)
                    .bizType(bizType)
                    .bizNo(bizNo)
                    .amount(amount)
                    .summary(summary)
                    .remark(remark)
                    .operator(operator)
                    .build();
        }
    }
}
