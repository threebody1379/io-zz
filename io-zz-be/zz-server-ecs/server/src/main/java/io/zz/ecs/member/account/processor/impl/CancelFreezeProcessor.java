package io.zz.ecs.member.account.processor.impl;

import io.zz.ecs.member.account.entity.MemberAccountFreeze;
import io.zz.ecs.member.account.processor.MemberAccountProcessor;
import io.zz.ecs.member.account.service.MemberAccountFreezeService;
import io.zz.ecs.member.account.service.MemberAccountService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 取消冻结：
 * 1. 查询该业务单号冻结中的记录
 * 2. 校验冻结余额充足、冻结金额一致
 * 3. 冻结金额转可用金额
 * 4. 冻结记录状态置为已取消
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CancelFreezeProcessor implements MemberAccountProcessor {
    private final MemberAccountService memberAccountService;
    private final MemberAccountFreezeService memberAccountFreezeService;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Long accountId = context.getAccount().getId();

        MemberAccountFreeze freezing = Optional.ofNullable(memberAccountFreezeService
                        .getFreezing(accountId, context.getBizType(), context.getBizNo()))
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("该业务单号不存在冻结记录"));

        Zssert.isTrue(Optional.ofNullable(context.getAccount().getFrozenAmount())
                        .orElse(BigDecimal.ZERO).compareTo(context.getAmount()) >= 0,
                ResultCode.INVALID_PARAMS, "冻结余额不足");
        Zssert.check(freezing.getAmount().compareTo(context.getAmount()) == 0,
                ResultCode.INVALID_PARAMS, "冻结金额与取消金额不一致");

        memberAccountService.applyAmount(accountId, MemberAccountService.ApplyAmountParam.builder()
                .action(MemberAccountService.ApplyAmountParam.Action.CANCEL_FREEZE)
                .amount(context.getAmount())
                .build());

        memberAccountFreezeService.updateStatus(freezing.getId(), MemberAccountFreeze.Status.CANCELED,
                context.getOperator());

        return ProcessResult.success(context.getTransNo(), accountId, context.getAccount().getType(), freezing);
    }
}
