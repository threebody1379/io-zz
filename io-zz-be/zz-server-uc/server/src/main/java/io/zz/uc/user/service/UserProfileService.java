package io.zz.uc.user.service;

import io.zz.support.common.web.WebOperator;
import io.zz.uc.user.service.profile.UserProfileProcessor;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;

/**
 * 用于维护用户资料
 */
public interface UserProfileService {

    ProcessResult process(ProcessorParam param);

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessorParam {
        private ProcessMode mode;
        private List<UserProfileProcessor.Action> actions;
        private Long id;
        private Map<String, Object> params;

        private String scene;
        private WebOperator operator;

        @Getter
        @AllArgsConstructor
        public enum ProcessMode {
            PROCESS("执行更新"),
            ENSURE("预处理");
            private final String desc;
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessResult {
        boolean success;
        String msg;
        Map<UserProfileProcessor.Action, UserProfileProcessor.ProcessResult> results;
    }
}
