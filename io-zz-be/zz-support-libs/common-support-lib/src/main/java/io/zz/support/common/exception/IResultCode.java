package io.zz.support.common.exception;

import com.google.common.base.Strings;
import io.zz.support.common.utils.VarParamFormatter;
import org.apache.commons.lang3.StringUtils;

import java.util.IllegalFormatException;

public interface IResultCode {
    /**
     * 返回错误码
     *
     * @return
     */
    String getCode();

    /**
     * 返回错误信息
     *
     * @return
     */
    String getMsg();

    /**
     * 用于快速返回一个BizException, 默认的msg
     *
     * @return
     */
    default BusinessException toException() {
        return new BusinessException(this);
    }

    /**
     * 用于快速返回一个BizException, 自定义的msg
     *
     * @return
     */
    default BusinessException toException(String customMsg) {
        String error = customMsg;
        String prefix = getExceptionPrefix();
        if (Strings.isNullOrEmpty(prefix)) {
            error = prefix + customMsg;
        }
        return new BusinessException(getCode(), error);
    }

    /**
     * 用于快速返回一个BizException, 自定义的msg. 支持参数填充
     *
     * @return
     */
    default BusinessException toException(String customMsg, Object... objects) {
        if (objects == null || objects.length == 0) {
            return toException(customMsg);
        }

        String msg = formatMessage(customMsg, objects);
        //如果最后一个参数是Throwable. 则将SimpleName附加到msg中
        if (objects[objects.length - 1] instanceof Throwable) {
            Throwable throwable = (Throwable) objects[objects.length - 1];
            msg = String.format("%s (%s)", msg, throwable.getClass().getSimpleName());
        }

        return toException(msg);
    }

    default String getExceptionPrefix() {
        return StringUtils.EMPTY;
    }

    private static String formatMessage(String messagePattern, Object... arguments) {
        if (messagePattern != null && !messagePattern.contains("{}") && messagePattern.contains("%")
                && arguments != null && arguments.length > 0) {
            try {
                return String.format(messagePattern, arguments);
            } catch (IllegalFormatException ignored) {
                // 非格式化文案中的 % 保持原样
            }
        }
        return VarParamFormatter.format(messagePattern, arguments);
    }
}
