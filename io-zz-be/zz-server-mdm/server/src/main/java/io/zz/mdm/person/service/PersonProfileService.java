package io.zz.mdm.person.service;

import io.zz.mdm.person.service.profile.PersonProfileProcessor;
import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;

/**
 * 用于维护人员资料：按 Action 分发到各 Processor，支持 ENSURE（预校验）/ PROCESS（执行）。
 */
public interface PersonProfileService {

    ProcessResult process(ProcessorParam param);

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessorParam {
        private ProcessMode mode;
        private List<PersonProfileProcessor.Action> actions;
        /** 人员 ID（必填） */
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
        Map<PersonProfileProcessor.Action, PersonProfileProcessor.ProcessResult> results;
    }
}
