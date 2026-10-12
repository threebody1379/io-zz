package io.zz.support.web.conditional;

import com.google.common.base.Strings;
import io.zz.support.common.enums.AppEnvEnum;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.env.Profiles;
import org.springframework.core.type.AnnotatedTypeMetadata;

import java.lang.annotation.*;

public class LocalCondition implements Condition {

    /**
     * 匹配local环境或idea启动环境
     */
    @Target({ElementType.TYPE, ElementType.METHOD})
    @Retention(RetentionPolicy.RUNTIME)
    @Documented
    @org.springframework.context.annotation.Conditional(LocalCondition.class)
    public @interface Conditional {

    }

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        if (context.getEnvironment().acceptsProfiles(Profiles.of(AppEnvEnum.local.name()))) {
            return true;
        }

        return Strings.nullToEmpty(System.getProperty("java.class.path")).contains("idea_rt.jar");
    }
}