package io.zz.infra.email.service.content;

import freemarker.template.Configuration;
import freemarker.template.Template;
import io.zz.infra.InfraResultCode;
import io.zz.infra.email.entity.EmailRule;
import io.zz.support.common.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

import java.io.StringWriter;
import java.util.Map;

/**
 * 使用 Freemarker 渲染邮件正文，规则中的 {@code templateContent} 直接作为模板字符串。
 *
 * @author dfb
 */
@Slf4j
@Component("freemarkerBuilder")
public class FreemarkerBuilder implements EmailContentBuilder, InitializingBean {
    private Configuration configuration;

    @Override
    public String build(EmailRule rule, Map<String, Object> params) {
        try {
            Template template = new Template(rule.getCode(), rule.getTemplateContent(), configuration);
            StringWriter out = new StringWriter();
            template.process(params, out);
            return out.toString();
        } catch (Exception e) {
            log.error("build content error, rule = {}, params = {}", rule, JsonUtil.toJsonString(params), e);
            throw InfraResultCode.EMAIL_TEMPLATE_ERROR.toException();
        }
    }

    @Override
    public void afterPropertiesSet() {
        configuration = new Configuration(Configuration.VERSION_2_3_33);
        configuration.setDefaultEncoding("utf-8");
    }
}
