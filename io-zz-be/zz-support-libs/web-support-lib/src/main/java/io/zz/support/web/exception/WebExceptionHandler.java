package io.zz.support.web.exception;

import com.google.common.base.Strings;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.web.resp.ApiResp;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@Slf4j
@ControllerAdvice
@RequiredArgsConstructor
public class WebExceptionHandler {

    private final AppRuntime appRuntime;

    @ExceptionHandler({BusinessException.class})
    @ResponseBody
    public ApiResp<Void> businessExceptionHandler(HttpServletRequest request, HttpServletResponse response, BusinessException e) {
        if (response.getStatus() != HttpStatus.OK.value()) {
            return ApiResp.error(appRuntime, e.getCode(), e.getMsg());
        }
        return ApiResp.error(appRuntime, e.getCode(), e.getMsg());
    }

    @ExceptionHandler(Exception.class)
    @ResponseBody
    public ApiResp<Void> defaultExceptionHandler(HttpServletRequest request, HttpServletResponse response, Exception e) {
        log.error("default exception handler, url = {}, error:", request.getRequestURI(), e);
        return ApiResp.error(appRuntime, ResultCode.RUNTIME_EXCEPTION);
    }

    //支持内部抛出的IllegalArgumentException, 如com.google.common.base.Preconditions.checkArgument()抛出的异常
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseBody
    public ApiResp<Void> illegalArgumentExceptionHandler(HttpServletRequest request, HttpServletResponse response, IllegalArgumentException e) {
        String errorMsg = Strings.isNullOrEmpty(e.getMessage()) ? "参数错误" : e.getMessage();
        return ApiResp.error(appRuntime, ResultCode.INVALID_PARAMS, errorMsg);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    @ResponseBody
    public ApiResp<Void> noResourceFoundExceptionHandler(HttpServletRequest request, HttpServletResponse response, NoResourceFoundException e) {
        return ApiResp.error(appRuntime, ResultCode.INVALID_PARAMS, "资源不存在");
    }

    //不支持的mediaType, 如请求期望的是@ReqeustBody. 但是传入的Context-Type是text/plain
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    @ResponseBody
    public ApiResp<Void> mediaTypeNotSupported(HttpServletRequest request, HttpMediaTypeNotSupportedException e) {
        String errorMsg = "不支持Type为 " + e.getContentType() + " 的请求";
        return ApiResp.error(appRuntime, ResultCode.INVALID_PARAMS, errorMsg);
    }


    //404 请求path无效
    @ExceptionHandler(NoHandlerFoundException.class)
    @ResponseBody
    public ApiResp<Void> noHandlerExceptionHandler(HttpServletResponse response) {
        //不打印日志. 经常有访问首页的请求
        return ApiResp.error(appRuntime, ResultCode.INVALID_PARAMS,
                "请求路径错误");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseBody
    public ApiResp<Void> httpMessageNotReadableExceptionHandler(HttpServletRequest request, HttpMessageNotReadableException e) {
        return ApiResp.error(appRuntime, ResultCode.INVALID_PARAMS,
                "请求无效, 参数错误");
    }

    @ExceptionHandler(TypeMismatchException.class)
    @ResponseBody
    public ApiResp<Void> typeMismatchExceptionHandler(HttpServletRequest request, TypeMismatchException e) {
        String errorMsg = "请求无效, 参数类型错误";
        return ApiResp.error(appRuntime, ResultCode.INVALID_PARAMS,
                errorMsg);
    }

    //对象类型参数错误
    @ExceptionHandler(BindException.class)
    @ResponseBody
    public ApiResp<Void> bindExceptionExceptionHandler(HttpServletRequest request, BindException e) {
        FieldError fieldError = e.getBindingResult().getFieldError();
        if (fieldError == null) {
            return ApiResp.error(appRuntime, ResultCode.INVALID_PARAMS,
                    "参数错误");
        }
        if (fieldError.contains(TypeMismatchException.class)) {
            String errorMsg = String.format("参数类型错误, 参数名: %s", fieldError.getField());
            return ApiResp.error(appRuntime, ResultCode.INVALID_PARAMS,
                    errorMsg);
        }
        String errorMsg = fieldError.getField() + " " + fieldError.getDefaultMessage();
        return ApiResp.error(appRuntime, ResultCode.INVALID_PARAMS.getCode(),
                errorMsg);
    }

    //包装类型参数绑定失败
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseBody
    public ApiResp<Void> methodArgumentTypeMismatchExceptionNotReadable(HttpServletRequest request, MethodArgumentTypeMismatchException e) {
        String errorMsg = String.format("参数类型错误, 参数名: %s", e.getName());
        return ApiResp.error(appRuntime, ResultCode.INVALID_PARAMS.getCode(),
                errorMsg);
    }

    //包装类型参数校验失败
    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseBody
    public ApiResp<Void> methodArgumentNotValidExceptionExceptionNotReadable(HttpServletRequest request, MethodArgumentNotValidException e) {
        String errorMsg = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(DefaultMessageSourceResolvable::getDefaultMessage)
                .orElse("参数校验失败");
        return ApiResp.error(appRuntime, ResultCode.INVALID_PARAMS.getCode(),
                errorMsg);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    @ResponseBody
    public ApiResp<Void> missingServletRequestParameterException(HttpServletRequest request, MissingServletRequestParameterException e) {
        String errorMsg = String.format("参数缺失[%s - %s]", e.getParameterName(), e.getParameterType());
        return ApiResp.error(appRuntime, ResultCode.INVALID_PARAMS.getCode(),
                errorMsg);
    }
}
