package io.zz.iam.sso.login;

import io.zz.iam.account.entity.Account;

/**
 * 登录凭证校验器：按登录参数类型提供对应的凭证校验
 *
 * @param <T> 登录参数类型
 */
public interface VerifyProvider<T extends LoginParam> {

    /**
     * 校验登录凭证（密码 / 验证码等），不通过直接抛业务异常
     *
     * @param param 登录参数
     * @param account  已加载的账户
     */
    void verify(T param, Account account);
}
