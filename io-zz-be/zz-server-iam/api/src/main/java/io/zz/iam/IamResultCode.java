package io.zz.iam;

import io.zz.support.common.exception.IResultCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum IamResultCode implements IResultCode {

    //登录认证相关 12xx
    APP_NOT_FOUND("1201", "应用不存在"),
    APP_DISABLED("1202", "应用已被禁用"),
    LOGIN_TYPE_FORBIDDEN("1203", "该应用不允许当前登录方式"),
    ACCOUNT_NOT_FOUND("1204", "账号不存在"),
    ACCOUNT_DISABLED("1205", "账号已被禁用"),
    PASSWORD_ERROR("1206", "用户名或密码错误"),
    SMS_CODE_ERROR("1207", "验证码错误或已过期"),
    UNSUPPORTED_LOGIN_TYPE("1208", "不支持的登录方式"),
    APP_VERSION_TOO_LOW("1209", "当前版本过低，请升级后再登录"),
    ACCOUNT_NO_ROLE("1210", "账号未分配角色，请联系管理员"),
    UNSUPPORTED_DOMAIN_TYPE("1211", "不支持的账号领域类型"),

    //用户协议相关 13xx
    AGREEMENT_NOT_FOUND("1301", "协议不存在或已停用"),
    AGREEMENT_LOGIN_REQUIRED("1302", "该协议需要登录后签署"),

    ;

    final private String code;
    final private String msg;
}
