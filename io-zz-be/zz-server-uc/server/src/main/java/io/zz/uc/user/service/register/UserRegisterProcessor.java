package io.zz.uc.user.service.register;

import io.zz.support.common.web.WebOperator;
import io.zz.uc.app.service.AppService;
import io.zz.uc.user.service.register.impl.UsernamePasswordRegisterProcessor;
import io.zz.uc.user.service.register.param.UsernamePasswordParam;
import lombok.*;

import java.util.Map;

public interface UserRegisterProcessor<T extends RegisterParam> {
    ProcessResult process(RegisterContext<T> context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RegisterContext<T extends RegisterParam> {
        Action action;
        AppService.AppDTO app;

        T params;

        String scene;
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
        USERNAME_PASSWORD("用户密码注册", UsernamePasswordRegisterProcessor.class, UsernamePasswordParam.class);


        private final String desc;

        private final Class<? extends UserRegisterProcessor> processor;
        private final Class<? extends RegisterParam> paramClazz;
    }
}
