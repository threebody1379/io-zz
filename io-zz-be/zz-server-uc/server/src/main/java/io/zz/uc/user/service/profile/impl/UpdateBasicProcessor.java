package io.zz.uc.user.service.profile.impl;

import io.zz.support.common.enums.GenderEnum;
import io.zz.support.common.json.JsonUtil;
import io.zz.uc.user.entity.User;
import io.zz.uc.user.service.UserService;
import io.zz.uc.user.service.profile.UserProfileProcessor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UpdateBasicProcessor implements UserProfileProcessor {
    private final UserService userService;

    @Override
    public ProcessResult process(ProfileContext context) {
        Param param = JsonUtil.toObject(context.getParams(), Param.class);
        userService.upsert(UserService.UpsertReq.builder()
                .user(User.builder()
                        .id(context.getUser().getId())
                        .gender(param.getGender())
                        .nickName(param.nickName)
                        .avatar(param.getAvatar())
                        .build())
                .scene(context.getScene())
                .operator(context.getOperator())
                .build());

        return null;
    }

    @Data
    private static class Param {
        private String nickName;
        private GenderEnum gender;
        private String avatar;
    }
}
