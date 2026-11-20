package io.zz.mdm.person.service.profile;

import io.zz.mdm.person.service.PersonService;
import io.zz.mdm.person.service.profile.impl.UpdateBasicProcessor;
import io.zz.mdm.person.service.profile.impl.UpdateEmailProcessor;
import io.zz.mdm.person.service.profile.impl.UpdateIdNoProcessor;
import io.zz.mdm.person.service.profile.impl.UpdateMobileProcessor;
import io.zz.mdm.person.service.profile.impl.UpdateOrgProcessor;
import io.zz.mdm.person.service.profile.impl.UpdatePostProcessor;
import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 人员资料更新处理器：每个 Action 对应一个 Processor，支持 ENSURE（预校验）/ PROCESS（执行）两阶段。
 * <p>
 * 与 iam 的 AccountProfileProcessor 同构；差异：人员主档由管理端维护，ENSURE 做格式 / 关联校验，不发送验证码。
 */
public interface PersonProfileProcessor {

    /** 更新前的预校验，如校验手机号格式、组织 / 岗位是否存在且启用 */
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
        PersonService.PersonDTO person;

        Map<String, Object> params;

        String scene;
        WebOperator operator;

        /** 请求是否显式带了某个参数（用于区分「不修改」与「清空」） */
        public boolean has(String key) {
            return params != null && params.containsKey(key);
        }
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
        UPDATE_BASIC("修改基本资料", UpdateBasicProcessor.class, 10),
        UPDATE_MOBILE("修改手机", UpdateMobileProcessor.class, 20),
        UPDATE_EMAIL("修改邮箱", UpdateEmailProcessor.class, 30),
        UPDATE_ID_NO("修改证件信息", UpdateIdNoProcessor.class, 40),
        UPDATE_ORG("修改所属组织", UpdateOrgProcessor.class, 50),
        UPDATE_POST("修改岗位", UpdatePostProcessor.class, 60),
        ;

        private final String desc;
        private final Class<? extends PersonProfileProcessor> processor;
        private final Integer priority;
    }
}
