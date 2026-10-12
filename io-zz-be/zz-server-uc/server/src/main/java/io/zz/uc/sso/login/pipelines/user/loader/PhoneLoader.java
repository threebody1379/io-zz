package io.zz.uc.sso.login.pipelines.user.loader;

import io.zz.uc.sso.login.LoadUserProvider;
import io.zz.uc.sso.login.LoginPipeline;
import io.zz.uc.sso.login.params.PhoneParam;
import io.zz.uc.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PhoneLoader implements LoadUserProvider<PhoneParam> {

    private final UserService userService;

    @Override
    public UserService.UserDTO load(LoginPipeline.LoginContext<PhoneParam> context) {

        return userService.list(UserService.ListReq.builder()
                .appId(context.getApp().getId())
                .phone(context.getParam().getPhone())
                .needOrg(true)
                .build()).stream().findFirst().orElse(null);
    }
}
