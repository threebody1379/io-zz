package io.zz.ecs.member.account.processor.impl;

import io.zz.ecs.member.account.entity.MemberAccountTrans;
import io.zz.ecs.member.account.processor.MemberAccountProcessor;
import io.zz.ecs.member.account.service.MemberAccountService;
import io.zz.ecs.member.account.service.MemberAccountTransService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 增加（充值/返积分/退款/调增）：
 * 1. 总金额、可用金额同步增加
 * 2. 记录一条进项（IN）流水
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AddProcessor implements MemberAccountProcessor {
    private final MemberAccountService memberAccountService;
    private final MemberAccountTransService memberAccountTransService;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        MemberAccountService.AmountDTO amount = memberAccountService.applyAmount(context.getAccount().getId(),
                MemberAccountService.ApplyAmountParam.builder()
                        .action(MemberAccountService.ApplyAmountParam.Action.ADD)
                        .amount(context.getAmount())
                        .build());

        MemberAccountTransService.MemberAccountTransDTO trans = memberAccountTransService.record(
                MemberAccountTransService.RecordReq.builder()
                        .accountId(context.getAccount().getId())
                        .memberId(context.getAccount().getMemberId())
                        .transNo(context.getTransNo())
                        .bizType(context.getBizType())
                        .bizNo(context.getBizNo())
                        .direction(MemberAccountTrans.Direction.IN)
                        .amount(context.getAmount())
                        .beforeSnapshot(amount.getOldValue())
                        .afterSnapshot(amount.getNewValue())
                        .summary(context.getSummary())
                        .remark(context.getRemark())
                        .operator(context.getOperator())
                        .build());

        return ProcessResult.success(context.getTransNo(), context.getAccount().getId(),
                context.getAccount().getType(), trans);
    }
}
