package io.zz.infra;

import io.zz.support.common.exception.IResultCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum InfraResultCode implements IResultCode {

    //邮件相关 10xx
    EMAIL_TEMPLATE_ERROR("1001", "邮件模板错误"),
    EMAIL_SEND_ERROR("1002", "邮件发送错误"),
    EMAIL_RULE_NOT_EXIST("1003", "邮件规则不存在"),
    EMAIL_PROVIDER_NOT_EXIST("1004", "邮件供应商不存在"),
    EMAIL_RECIPIENTS_NOT_EXIST("1005", "邮件收件人不存在"),
    EMAIL_LOG_NOT_EXIST("1006", "邮件日志不存在"),
    EMAIL_BUILD_ERROR("1007", "邮件内容构建失败"),

    //短信相关 11xx
    SMS_TEMPLATE_NOT_EXIST("1101", "短信模板不存在"),
    SMS_PROVIDER_NOT_EXIST("1102", "短信供应商不存在"),
    SMS_SEND_ERROR("1103", "短信发送错误"),
    SMS_BUILD_ERROR("1104", "短信内容构建失败"),
    SMS_MSG_NOT_EXIST("1105", "短信消息不存在"),
    SMS_MOBILE_NOT_EXIST("1106", "接收手机号不存在"),
    SMS_TEMPLATE_ERROR("1107", "短信模板错误"),

    //验证码相关 12xx
    CAPTCHA_RULE_NOT_EXIST("1201", "验证码规则不存在"),
    CAPTCHA_NOT_EXIST("1202", "验证码不存在或已失效"),
    CAPTCHA_CODE_ERROR("1203", "验证码错误"),
    CAPTCHA_CODE_EXPIRED("1204", "验证码已过期"),
    CAPTCHA_SEND_ERROR("1205", "验证码发送失败"),
    CAPTCHA_RECIPIENT_INVALID("1206", "接收方不合法"),

    ;


    final private String code;
    final private String msg;
}
