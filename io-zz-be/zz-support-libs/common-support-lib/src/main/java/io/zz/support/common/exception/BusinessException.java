package io.zz.support.common.exception;


import lombok.Getter;

import java.io.Serial;

/**
 * 统一业务异常父类
 *
 */
@Getter
public class BusinessException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = -4949212560571865637L;

    public BusinessException(IResultCode resultCode) {
        super(String.format("BusinessException{errorCode:%s, errorMsg:%s}", resultCode.getCode(), resultCode.getMsg()));
        this.code = resultCode.getCode();
        this.msg = resultCode.getMsg();
    }

    public BusinessException(IResultCode resultCode, Throwable cause) {
        super(String.format("BusinessException{errorCode:%s, errorMsg:%s}", resultCode.getCode(), resultCode.getMsg()), cause);
        this.code = resultCode.getCode();
        this.msg = resultCode.getMsg();
    }

    public BusinessException(String code, String msg) {
        super(String.format("BusinessException{errorCode:%s, errorMsg:%s}", code, msg));
        this.code = code;
        this.msg = msg;
    }

    public BusinessException(String code, String msg, Throwable cause) {
        super(String.format("BusinessException{errorCode:%s, errorMsg:%s}", code, msg), cause);
        this.code = code;
        this.msg = msg;
    }

    /**
     * 异常码
     */
    final private String code;
    /**
     * 异常信息
     */
    final private String msg;
}
