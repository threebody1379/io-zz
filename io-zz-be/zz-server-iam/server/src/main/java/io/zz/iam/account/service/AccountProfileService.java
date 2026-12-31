package io.zz.iam.account.service;

import io.zz.support.common.web.WebOperator;
import io.zz.iam.account.service.profile.AccountProfileProcessor;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;

/**
 * 用于维护账号资料
 */
public interface AccountProfileService {

    ProcessResult process(ProcessorParam param);

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessorParam {
        private ProcessMode mode;
        private List<AccountProfileProcessor.Action> actions;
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
        Map<AccountProfileProcessor.Action, AccountProfileProcessor.ProcessResult> results;
    }
}
