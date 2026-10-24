package io.zz.ecs.member.account.processor.impl;

import io.zz.ecs.member.account.entity.MemberAccountFreeze;
import io.zz.ecs.member.account.entity.MemberAccountTrans;
import io.zz.ecs.member.account.processor.MemberAccountProcessor;
import io.zz.ecs.member.account.service.MemberAccountFreezeService;
import io.zz.ecs.member.account.service.MemberAccountService;
import io.zz.ecs.member.account.service.MemberAccountTransService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 扣减：
 * 1. 存在冻结记录：校验冻结金额一致，从冻结金额扣减（冻结记录置为已完成）
 * 2. 不存在冻结记录：校验可用余额充足，从可用金额直接扣减
 * 3. 记录一条出项（OUT）流水
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SubtractProcessor implements MemberAccountProcessor {
    private final MemberAccountService memberAccountService;
    private final MemberAccountFreezeService memberAccountFreezeService;
    private final MemberAccountTransService memberAccountTransService;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Long accountId = context.getAccount().getId();

        Optional<MemberAccountFreeze> freezing = Optional.ofNullable(memberAccountFreezeService
                .getFreezing(accountId, context.getBizType(), context.getBizNo()));
        MemberAccountService.ApplyAmountParam.Action action;
        if (freezing.isPresent()) {
            Zssert.check(freezing.get().getAmount().compareTo(context.getAmount()) == 0,
                    ResultCode.INVALID_PARAMS, "冻结金额与扣款金额不一致");
            action = MemberAccountService.ApplyAmountParam.Action.SUBTRACT_FREEZE;
        } else {
            Zssert.isTrue(Optional.ofNullable(context.getAccount().getAvailableAmount())
                            .orElse(BigDecimal.ZERO).compareTo(context.getAmount()) >= 0,
                    ResultCode.INVALID_PARAMS, "可用余额不足");
            action = MemberAccountService.ApplyAmountParam.Action.SUBTRACT_DIRECT;
        }

        MemberAccountService.AmountDTO amount = memberAccountService.applyAmount(accountId,
                MemberAccountService.ApplyAmountParam.builder()
                        .action(action)
                        .amount(context.getAmount())
                        .build());

        // 有冻结记录：标记冻结已完成
        freezing.ifPresent(e -> memberAccountFreezeService.updateStatus(e.getId(),
                MemberAccountFreeze.Status.SUCCESS, context.getOperator()));

        MemberAccountTransService.MemberAccountTransDTO trans = memberAccountTransService.record(
                MemberAccountTransService.RecordReq.builder()
                        .accountId(accountId)
                        .memberId(context.getAccount().getMemberId())
                        .transNo(context.getTransNo())
                        .bizType(context.getBizType())
                        .bizNo(context.getBizNo())
                        .direction(MemberAccountTrans.Direction.OUT)
                        .amount(context.getAmount())
                        .beforeSnapshot(amount.getOldValue())
                        .afterSnapshot(amount.getNewValue())
                        .summary(context.getSummary())
                        .remark(context.getRemark())
                        .operator(context.getOperator())
                        .build());

        return ProcessResult.success(context.getTransNo(), accountId, context.getAccount().getType(), trans);
    }
}
