package io.zz.support.common.web.resp;

import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.exception.IResultCode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiResp<T> {
    public static final String SUCCESS_CODE = "0000200";

    protected String code;

    protected String msg;

    protected T data;

    public static <T> ApiResp<T> success() {
        return success(null);
    }

    public static <T> ApiResp<T> success(T data) {
        return ApiResp.<T>builder()
                .code(SUCCESS_CODE)
                .data(data)
                .build();
    }

    public static ApiResp<Void> error(AppRuntime appRuntime, IResultCode resultCode) {
        return error(appRuntime, resultCode.getCode(), resultCode.getMsg());
    }

    public static ApiResp<Void> error(AppRuntime appRuntime, IResultCode resultCode, String errorMsg) {
        return error(appRuntime, resultCode.getCode(), errorMsg);
    }

    public static ApiResp<Void> error(AppRuntime appRuntime, String errorCode, String errorMsg) {
        String code = errorCode;
        if (appRuntime != null && StringUtils.length(errorCode) != 7) {
            code = appRuntime.getServerCode() + errorCode;
        }
        return ApiResp.<Void>builder()
                .code(code)
                .msg(errorMsg)
                .build();
    }
}
