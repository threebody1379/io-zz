package io.zz.uc.sso.login;

import io.zz.uc.user.service.UserService;

public interface LoadUserProvider<T extends LoginParam> {

    UserService.UserDTO load(LoginPipeline.LoginContext<T> context);
}
