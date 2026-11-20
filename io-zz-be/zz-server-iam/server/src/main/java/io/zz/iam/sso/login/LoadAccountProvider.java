package io.zz.iam.sso.login;

import io.zz.iam.account.service.AccountService;

public interface LoadAccountProvider<T extends LoginParam> {

    AccountService.AccountDTO load(LoginPipeline.LoginContext<T> context);
}
