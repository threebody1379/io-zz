package io.zz.support.common.exception;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public enum ResultCode implements IResultCode {
    //特殊权限相关的错误代码, 带了prefix 避免不同服务的令牌错误码不一致
    TOKEN_INVALID("0004001", "令牌无效"),
    TOKEN_EXPIRED("0004001", "令牌已过期"),

    RUNTIME_EXCEPTION("0001", "系统异常，请重试"),
    INVALID_PARAMS("0002", "请求参数格式错误"),
    NETWORK_FAILURE("0003", "内部网络错误"),
    PROCESS_TIMEOUT("0004", "内部处理超时"),
    OPERATE_TOO_FREQUENTLY("0005", "操作过于频繁"),
    ENTITY_NOT_FOUND("0006", "找不到该实体"),
    ;

    final private String code;

    final private String msg;
}
