package io.zz.iam.account.service.impl;

import com.google.common.base.Strings;
import io.zz.iam.IamResultCode;
import io.zz.iam.account.service.AccountProfileService;
import io.zz.iam.account.service.AccountService;
import io.zz.iam.account.service.profile.AccountProfileProcessor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountProfileServiceImpl implements AccountProfileService {
    private final AccountService accountService;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional
    public ProcessResult process(ProcessorParam param) {
        AccountService.AccountDTO account = accountService.list(AccountService.ListReq.builder()
                        .id(param.getId())
                        .build()).stream().findFirst()
                .orElseThrow(IamResultCode.ACCOUNT_NOT_FOUND::toException);

        List<Pair<AccountProfileProcessor.Action, AccountProfileProcessor.ProcessResult>> results = param.getActions().stream()
                .map(e -> {
                    AccountProfileProcessor bean = applicationContext.getBean(e.getProcessor());
                    AccountProfileProcessor.ProfileContext context = AccountProfileProcessor.ProfileContext.builder()
                            .account(account)
                            .action(e)
                            .params(param.getParams())
                            .scene(param.getScene())
                            .operator(param.getOperator())
                            .build();
                    AccountProfileProcessor.ProcessResult process;
                    if (param.getMode() == ProcessorParam.ProcessMode.PROCESS) {
                        process = bean.process(context);
                    } else {
                        process = bean.ensure(context);
                    }
                    return Pair.of(e, Optional.ofNullable(process).orElse(AccountProfileProcessor.ProcessResult.success()));
                })
                .toList();


        return ProcessResult.builder()
                .success(results.stream().allMatch(p -> p.getValue().isSuccess()))
                .msg(results.stream()
                        .map(e -> e.getValue().getMsg())
                        .filter(p -> !Strings.isNullOrEmpty(p))
                        .findFirst().orElse(StringUtils.EMPTY))
                .results(results.stream().collect(Collectors.toMap(Pair::getKey, Pair::getValue)))
                .build();
    }
}
