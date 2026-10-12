package io.zz.uc.user.service.profile.impl;

import com.google.common.base.Strings;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.uc.user.entity.User;
import io.zz.uc.user.service.UserService;
import io.zz.uc.user.service.profile.UserProfileProcessor;
import io.zz.uc.user.utils.PasswordUtils;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UpdatePasswordProcessor implements UserProfileProcessor {
    private final UserService userService;

    @Override
    public ProcessResult process(ProfileContext context) {
        Param param = JsonUtil.toObject(context.getParams(), Param.class);
        Zssert.checkStringNotEmpty(param.getNewPassword(), "新密码不能为空");

        if (!Strings.isNullOrEmpty(param.getOldPassword())) {
            Zssert.isTrue(PasswordUtils.isMatch(param.getOldPassword(), context.getUser().getPassword()), "原密码错误");
        }
        userService.upsert(UserService.UpsertReq.builder()
                .user(User.builder()
                        .id(context.getUser().getId())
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
