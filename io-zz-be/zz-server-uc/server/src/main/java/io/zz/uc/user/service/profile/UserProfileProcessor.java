package io.zz.uc.user.service.profile;

import io.zz.support.common.web.WebOperator;
import io.zz.uc.user.service.UserService;
import io.zz.uc.user.service.profile.impl.UpdateBasicProcessor;
import io.zz.uc.user.service.profile.impl.UpdateEmailProcessor;
import io.zz.uc.user.service.profile.impl.UpdatePasswordProcessor;
import io.zz.uc.user.service.profile.impl.UpdatePhoneProcessor;
import lombok.*;

import java.util.Map;

public interface UserProfileProcessor {

    /**
     * 更新前的预校验 如 校验新的手机号
     */
    default ProcessResult ensure(ProfileContext context) {
        return ProcessResult.success();
    }

    ProcessResult process(ProfileContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProfileContext {
        Action action;
        UserService.UserDTO user;

        Map<String, Object> params;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessResult {
        boolean success;
        String msg;
        Map<String, Object> data;

        public static ProcessResult success() {
            return ProcessResult.builder()
                    .success(true)
                    .build();
        }

        public static ProcessResult success(Map<String, Object> data) {
            return ProcessResult.builder()
                    .success(true)
                    .data(data)
                    .build();
        }


        public static ProcessResult fail(String msg) {
            return ProcessResult.builder()
                    .success(false)
                    .msg(msg)
                    .build();
        }
    }

    @Getter
    @AllArgsConstructor
    enum Action {
        UPDATE_PASSWORD("修改密码", UpdatePasswordProcessor.class, 10),
        UPDATE_BASIC("修改基本资料", UpdateBasicProcessor.class, 20),
        UPDATE_EMAIL("修改邮箱", UpdateEmailProcessor.class, 30),
        UPDATE_PHONE("修改手机", UpdatePhoneProcessor.class, 30);

        private final String desc;

        private final Class<? extends UserProfileProcessor> processor;
        private final Integer priority;
    }
}
