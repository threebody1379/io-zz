package io.zz.infra.email.service.content;

import io.zz.infra.email.entity.EmailRule;
import org.apache.commons.text.StringSubstitutor;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 简单占位符渲染器，使用 {@link StringSubstitutor} 替换 ${key} 形式的占位符。
 *
 * @author dfb
 */
@Component("simpleBuilder")
public class SimpleBuilder implements EmailContentBuilder {
    @Override
    public String build(EmailRule rule, Map<String, Object> params) {
        StringSubstitutor sub = new StringSubstitutor(params);
        return sub.replace(rule.getTemplateContent());
    }
}
