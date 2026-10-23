package io.zz.ecs.member.account.processor.impl;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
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
 * 冻结：
 * 1. 校验可用余额充足
 * 2. 校验同一业务单号不存在冻结中的记录（防止重复冻结）
 * 3. 可用金额转冻结金额
 * 4. 生成冻结记录（状态=冻结中）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FreezeProcessor implements MemberAccountProcessor {
    private final MemberAccountService memberAccountService;
    private final MemberAccountFreezeService memberAccountFreezeService;

    @Override
    public ProcessResult process(ProcessContext context) {
        context.check();
        Long accountId = context.getAccount().getId();

        Zssert.isTrue(Optional.ofNullable(context.getAccount().getAvailableAmount())
                        .orElse(BigDecimal.ZERO).compareTo(context.getAmount()) >= 0,
                ResultCode.INVALID_PARAMS, "可用余额不足");

        Zssert.check(Optional.ofNullable(memberAccountFreezeService
                        .getFreezing(accountId, context.getBizType(), context.getBizNo()))
                        .isEmpty(),
                ResultCode.INVALID_PARAMS, "该业务单号已存在冻结记录");

        memberAccountService.applyAmount(accountId, MemberAccountService.ApplyAmountParam.builder()
                .action(MemberAccountService.ApplyAmountParam.Action.FREEZE)
                .amount(context.getAmount())
                .build());

        String freezeNo = IdWorker.getIdStr(MemberAccountFreeze.class);
        MemberAccountFreezeService.MemberAccountFreezeDTO freeze = memberAccountFreezeService.create(
                MemberAccountFreezeService.CreateReq.builder()
                        .accountId(accountId)
                        .memberId(context.getAccount().getMemberId())
                        .freezeNo(freezeNo)
                        .transNo(context.getTransNo())
                        .bizType(context.getBizType())
                        .bizNo(context.getBizNo())
                        .amount(context.getAmount())
                        .summary(context.getSummary())
                        .remark(context.getRemark())
                        .operator(context.getOperator())
                        .build());

        return ProcessResult.success(context.getTransNo(), accountId, context.getAccount().getType(), freeze);
    }
}
