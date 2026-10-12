package io.zz.infra.email.service.content;


import io.zz.infra.email.entity.EmailRule;

import java.util.Map;

/**
 * 通过模版与参数构建邮件内容。
 *
 * @author dfb
 */
public interface EmailContentBuilder
{
    /**
     * 基于规则模板与参数渲染邮件正文。
     */
    String build(EmailRule rule, Map<String, Object> params);
}
