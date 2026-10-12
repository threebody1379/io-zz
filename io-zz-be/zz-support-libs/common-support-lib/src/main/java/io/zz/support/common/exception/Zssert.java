package io.zz.support.common.exception;

import com.google.common.base.Strings;

import java.util.Collection;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import static io.zz.support.common.exception.ResultCode.INVALID_PARAMS;


public abstract class Zssert {

    /**
     * 抛业务异常
     *
     * @param errorCode
     */
    public static void throwError(IResultCode errorCode) {
        throw new BusinessException(errorCode);
    }

    /**
     * 覆盖errorCode消息并抛业务异常
     *
     * @param errorCode
     * @param overrideMessage
     */
    public static void throwError(IResultCode errorCode, String overrideMessage) {
        throw new BusinessException(errorCode.getCode(), overrideMessage);
    }

    /**
     * 断言表达式为true， 否则抛业务异常
     *
     * @param expression
     */
    public static void isTrue(boolean expression, String msg) {
        if (!expression) {
            throw INVALID_PARAMS.toException(msg);
        }
    }

    /**
     * 断言表达式为true， 否则抛业务异常
     *
     * @param expression
     * @param errorCode
     */
    public static void isTrue(boolean expression, IResultCode errorCode) {
        if (!expression) {
            throw new BusinessException(errorCode);
        }
    }

    /**
     * 断言表达式为true， 否则抛业务异常，并覆盖业务异常消息
     *
     * @param expression
     * @param errorCode
     * @param overrideMessage
     */
    public static void isTrue(boolean expression, IResultCode errorCode, String overrideMessage) {
        if (!expression) {
            throw new BusinessException(errorCode.getCode(), overrideMessage);
        }
    }

    /**
     * 断言表达式为false， 否则抛业务异常
     *
     * @param expression
     * @param errorCode
     */
    public static void isFalse(boolean expression, IResultCode errorCode) {
        isTrue(!expression, errorCode);
    }

    /**
     * 断言表达式为false， 否则抛业务异常，并覆盖业务异常消息
     *
     * @param expression
     * @param errorCode
     * @param overrideMessage
     */
    public static void isFalse(boolean expression, IResultCode errorCode, String overrideMessage) {
        isTrue(!expression, errorCode, overrideMessage);
    }

    /**
     * 断言对象为null， 否则抛业务异常。
     *
     * @param object
     * @param errorCode
     */
    public static void isNull(Object object, IResultCode errorCode) {
        isTrue(object == null, errorCode);
    }

    /**
     * 断言对象为null， 否则抛业务异常，并覆盖业务异常消息
     *
     * @param object
     * @param errorCode
     * @param overrideMessage
     */
    public static void isNull(Object object, IResultCode errorCode, String overrideMessage) {
        isTrue(object == null, errorCode, overrideMessage);
    }

    /**
     * 断言对象非空， 否则抛业务异常，并覆盖业务异常消息
     *
     * @param object
     * @param errorCode
     */
    public static void notNull(Object object, IResultCode errorCode) {
        isTrue(object != null, errorCode);
    }

    /**
     * 断言对象非空， 否则抛业务异常，并覆盖业务异常消息
     *
     * @param object
     * @param errorCode
     * @param overrideMessage
     */
    public static void notNull(Object object, IResultCode errorCode, String overrideMessage) {
        isTrue(object != null, errorCode, overrideMessage);
    }

    public static void check(boolean expect, String code, String msg) {
        if (!expect) {
            throw new BusinessException(code, msg);
        }
    }

    public static void check(boolean expect, IResultCode resultCode) {
        if (!expect) {
            throw resultCode.toException();
        }
    }

    public static void check(boolean expect, IResultCode resultCode, String msg, Object... objects) {
        if (!expect) {
            throw resultCode.toException(msg, objects);
        }
    }

    public static <T extends Throwable> void check(boolean expect, Supplier<? extends T> supplier) throws T {
        if (!expect) {
            throw supplier.get();
        }
    }

    public static void checkEquals(Object source, Object target, String msg) {
        if (!Objects.equals(source, target)) {
            throw INVALID_PARAMS.toException(msg);
        }
    }

    public static void checkEquals(Object source, Object target, IResultCode resultCode) {
        if (!Objects.equals(source, target)) {
            throw resultCode.toException();
        }
    }

    public static void checkEquals(Object source, Object target, String msg, Object... objects) {
        if (!Objects.equals(source, target)) {
            throw INVALID_PARAMS.toException(msg, objects);
        }
    }

    public static void checkEquals(Object source, Object target, IResultCode resultCode, String msg, Object... objects) {
        if (!Objects.equals(source, target)) {
            throw resultCode.toException(msg, objects);
        }
    }

    public static void checkNonNull(Object target, String msg) {
        if (Objects.isNull(target)) {
            throw INVALID_PARAMS.toException(msg);
        }
    }

    public static void checkNonNull(Object target, IResultCode resultCode) {
        if (Objects.isNull(target)) {
            throw resultCode.toException();
        }
    }

    public static void checkNonNull(Object target, String msg, Object... objects) {
        if (Objects.isNull(target)) {
            throw INVALID_PARAMS.toException(msg, objects);
        }
    }

    public static void checkNonNull(Object target, IResultCode resultCode, String msg, Object... objects) {
        if (Objects.isNull(target)) {
            throw resultCode.toException(msg, objects);
        }
    }

    public static void checkNotEmpty(Collection coll, String msg) {
        if (coll == null || coll.isEmpty()) {
            throw INVALID_PARAMS.toException(msg);
        }
    }

    public static void checkNotEmpty(Collection coll, IResultCode resultCode) {
        if (coll == null || coll.isEmpty()) {
            throw resultCode.toException();
        }
    }

    public static void checkNotEmpty(Collection coll, String msg, Object... objects) {
        if (coll == null || coll.isEmpty()) {
            throw INVALID_PARAMS.toException(msg, objects);
        }
    }

    public static void checkNotEmpty(Collection coll, IResultCode resultCode, String msg, Object... objects) {
        if (coll == null || coll.isEmpty()) {
            throw resultCode.toException(msg, objects);
        }
    }

    public static void checkStringNotEmpty(String str, String msg) {
        if (Strings.isNullOrEmpty(str)) {
            throw INVALID_PARAMS.toException(msg);
        }
    }

    public static void checkStringNotEmpty(String str, IResultCode resultCode) {
        if (Strings.isNullOrEmpty(str)) {
            throw resultCode.toException();
        }
    }

    public static void checkStringNotEmpty(String str, String msg, Object... objects) {
        if (Strings.isNullOrEmpty(str)) {
            throw INVALID_PARAMS.toException(msg, objects);
        }
    }

    public static void checkStringNotEmpty(String str, IResultCode resultCode, String msg, Object... objects) {
        if (Strings.isNullOrEmpty(str)) {
            throw resultCode.toException(msg, objects);
        }
    }

    public static void checkStringMatch(String str, Pattern pattern, String msg, Object... objects) {
        if (!pattern.matcher(str).matches()) {
            throw INVALID_PARAMS.toException(msg, objects);
        }
    }
}
