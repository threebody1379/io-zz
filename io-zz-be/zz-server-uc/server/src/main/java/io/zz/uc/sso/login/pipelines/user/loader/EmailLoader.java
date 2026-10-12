package io.zz.uc.sso.login.pipelines.user.loader;

import io.zz.uc.sso.login.LoadUserProvider;
import io.zz.uc.sso.login.LoginPipeline;
import io.zz.uc.sso.login.params.EmailParam;
import io.zz.uc.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class EmailLoader implements LoadUserProvider<EmailParam> {

    private final UserService userService;

    @Override
    public UserService.UserDTO load(LoginPipeline.LoginContext<EmailParam> context) {
        return userService.list(UserService.ListReq.builder()
                        .appId(context.getApp().getId())
                        .email(context.getParam().getEmail())
                        .needOrg(true)
                        .build())
                .stream().findFirst().orElse(null);
    }
}
