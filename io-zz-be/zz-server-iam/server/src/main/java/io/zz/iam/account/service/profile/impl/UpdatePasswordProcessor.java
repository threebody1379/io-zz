package io.zz.iam.account.service.profile.impl;

import com.google.common.base.Strings;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.iam.account.entity.Account;
import io.zz.iam.account.service.AccountService;
import io.zz.iam.account.service.profile.AccountProfileProcessor;
import io.zz.iam.account.utils.PasswordUtils;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UpdatePasswordProcessor implements AccountProfileProcessor {
    private final AccountService accountService;

    @Override
    public ProcessResult process(ProfileContext context) {
        Param param = JsonUtil.toObject(context.getParams(), Param.class);
        Zssert.checkStringNotEmpty(param.getNewPassword(), "新密码不能为空");

        if (!Strings.isNullOrEmpty(param.getOldPassword())) {
            Zssert.isTrue(PasswordUtils.isMatch(param.getOldPassword(), context.getAccount().getPassword()), "原密码错误");
        }
        accountService.upsert(AccountService.UpsertReq.builder()
                .account(Account.builder()
                        .id(context.getAccount().getId())
                        .password(param.getNewPassword())
                        .build())
                .scene(context.getScene())
                .operator(context.getOperator())
                .build());

        return null;
    }

    @Data
    private static class Param {
        String oldPassword;
        String newPassword;
    }
}
