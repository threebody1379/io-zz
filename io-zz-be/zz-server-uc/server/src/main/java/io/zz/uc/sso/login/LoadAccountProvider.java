package io.zz.uc.sso.login;

import io.zz.uc.account.service.AccountService;

public interface LoadAccountProvider<T extends LoginParam> {

    AccountService.AccountDTO load(LoginPipeline.LoginContext<T> context);
}
