package io.zz.uc.sso.login.pipelines.user.loader;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.web.config.WebProperties;
import io.zz.support.common.utils.TokenUtils;
import io.zz.support.common.web.context.ZzUser;
import io.zz.uc.sso.login.LoadUserProvider;
import io.zz.uc.sso.login.LoginPipeline;
import io.zz.uc.sso.login.params.RefreshTokenParam;
import io.zz.uc.user.entity.UserSession;
import io.zz.uc.user.service.UserService;
import io.zz.uc.user.service.UserSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RefreshTokenUserLoader implements LoadUserProvider<RefreshTokenParam> {

    private final UserService userService;
    private final WebProperties webProperties;
    private final UserSessionService userSessionService;

    @Override
    public UserService.UserDTO load(LoginPipeline.LoginContext<RefreshTokenParam> context) {
        ZzUser zzUser = TokenUtils.decode(context.getParam().getRefreshToken(), webProperties.getContext().getSecretKey());

        //刷新token时 原session必须有效
        UserSessionService.UserSessionDTO session = userSessionService.list(UserSessionService.ListReq.builder()
                .id(zzUser.getSessionId())
                .build()).stream().findFirst().orElseThrow(ResultCode.TOKEN_INVALID::toException);
        Zssert.check(session.getStatus() == UserSession.Status.LOGGED_IN, ResultCode.TOKEN_INVALID);
        context.setUserSession(session);

        // 校验Session是否退出
        return userService.list(UserService.ListReq.builder()
                .id(zzUser.getId())
                .needOrg(true)
                .build()).stream().findFirst().orElse(null);
    }
}
